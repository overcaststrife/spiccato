package com.overcast.spiccato.kennebec.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.overcast.spiccato.kennebec.data.ArtworkKey
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class NowPlaying(
    val trackId: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val artwork: ArtworkKey?,
)

@Immutable
data class PlayerState(
    val track: NowPlaying? = null,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val hasError: Boolean = false,
    val hasNext: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queueIndex: Int = 0,
    /** Changes when the queue or its order does. */
    val queueVersion: Int = 0,
    /** Changes on every seek or track change, so position-driven UI can resynchronise at once. */
    val positionEpoch: Int = 0,
)

/**
 * The UI's view of the playback service. Holds a [MediaController] only while the UI is visible;
 * the service keeps playing without it. Main thread only.
 */
@OptIn(UnstableApi::class)
class PlayerConnection(private val context: Context) {

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _skippedTracks = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Titles of files that could not be played. */
    val skippedTracks: SharedFlow<String> = _skippedTracks.asSharedFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val connecting = MediaController.Builder(context, token).setListener(controllerListener).buildAsync()
        future = connecting
        connecting.addListener({
            if (future !== connecting) return@addListener
            val connected = runCatching { Futures.getDone(connecting) }.getOrNull()
            if (connected == null) {
                future = null
                return@addListener
            }
            controller = connected
            connected.addListener(playerListener)
            publish(connected, queueChanged = true, moved = true)
            pending?.invoke(connected)
            pending = null
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        controller?.removeListener(playerListener)
        controller = null
        pending = null
        future?.let(MediaController::releaseFuture)
        future = null
    }

    val positionMs: Long
        get() = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun playLibraryFrom(trackId: Long) = withController {
        it.sendCustomCommand(
            SessionCommands.PlayLibrary,
            Bundle().apply { putLong(SessionCommands.ARG_TRACK_ID, trackId) },
        )
    }

    /** Also recovers from an error (prepares again) and from the end of the queue (starts over). */
    fun togglePlay() = withController { Util.handlePlayPauseButtonAction(it) }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Queue positions in the order they will play, honouring shuffle. */
    fun queueOrder(): IntArray {
        val player = controller ?: return IntArray(0)
        val timeline = player.currentTimeline
        val order = IntArray(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
        var count = 0
        while (index != C.INDEX_UNSET && count < order.size) {
            order[count++] = index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        }
        return if (count == order.size) order else order.copyOf(count)
    }

    fun queueItem(index: Int): NowPlaying? {
        val player = controller ?: return null
        return if (index in 0 until player.mediaItemCount) player.getMediaItemAt(index).toNowPlaying() else null
    }

    fun playQueueItem(index: Int) = withController {
        if (index !in 0 until it.mediaItemCount) return@withController
        it.seekToDefaultPosition(index)
        Util.handlePlayButtonAction(it)
    }

    fun removeQueueItem(index: Int) = withController {
        if (index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    /** Runs now, or once connected if a connection is being made. */
    private fun withController(action: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) action(connected) else if (future != null) pending = action
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(
            player,
            queueChanged = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            ),
            moved = events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION),
        )
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (this@PlayerConnection.controller !== controller) return
            this@PlayerConnection.controller = null
            future = null
            _state.value = PlayerState()
        }

        override fun onCustomCommand(
            controller: MediaController,
            command: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (command == SessionCommands.TrackSkipped) {
                _skippedTracks.tryEmit(args.getString(SessionCommands.ARG_TITLE).orEmpty())
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun publish(player: Player, queueChanged: Boolean, moved: Boolean) {
        val previous = _state.value
        val item = player.currentMediaItem
        val duration = player.duration.takeIf { it != C.TIME_UNSET }
            ?: item?.mediaMetadata?.durationMs
            ?: 0L
        _state.value = PlayerState(
            track = item?.toNowPlaying(),
            durationMs = duration.coerceAtLeast(0L),
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            playbackState = player.playbackState,
            hasError = player.playerError != null,
            hasNext = player.hasNextMediaItem(),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            queueIndex = player.currentMediaItemIndex,
            queueVersion = previous.queueVersion + if (queueChanged) 1 else 0,
            positionEpoch = previous.positionEpoch + if (moved) 1 else 0,
        )
    }

    private fun MediaItem.toNowPlaying() = NowPlaying(
        trackId = mediaId.toLongOrNull() ?: -1L,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString(),
        album = mediaMetadata.albumTitle?.toString(),
        artwork = ArtworkKey.fromUri(mediaMetadata.artworkUri),
    )
}
