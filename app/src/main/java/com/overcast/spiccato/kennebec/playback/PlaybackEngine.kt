package com.overcast.spiccato.kennebec.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.overcast.spiccato.kennebec.data.LibraryRepository
import com.overcast.spiccato.kennebec.data.PlaybackStateStore
import com.overcast.spiccato.kennebec.data.restoreFrom
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Queue building, restoration, shuffle order and error recovery around one [ExoPlayer]. */
@OptIn(UnstableApi::class)
internal class PlaybackEngine(
    private val player: ExoPlayer,
    private val library: LibraryRepository,
    private val store: PlaybackStateStore,
    scope: CoroutineScope,
    writeScope: CoroutineScope,
    private val onTrackSkipped: (title: String) -> Unit,
) : Player.Listener {

    private val skipPolicy = SkipPolicy()
    private val saver = PlaybackSaver(player, store, scope, writeScope)
    private var itemCount = 0

    init {
        player.addListener(this)
        player.addListener(saver)
    }

    /** Loads the last session paused and unprepared, so opening the app touches no decoder. */
    suspend fun restore() {
        val modes = store.loadModes()
        if (player.mediaItemCount == 0) {
            player.repeatMode = modes.repeatMode
            player.shuffleModeEnabled = modes.shuffle
        }
        val saved = savedItems() ?: return
        // The user may have started something else while the library was being read.
        if (player.mediaItemCount > 0) return
        player.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
    }

    /** The saved queue, or null when there is nothing (left) to resume. */
    suspend fun savedItems(): MediaItemsWithStartPosition? {
        val saved = store.load() ?: return null
        val tracks = library.tracks()
        return withContext(Dispatchers.Default) {
            saved.restoreFrom(tracks)?.let { queue ->
                MediaItemsWithStartPosition(queue.tracks.map { it.toMediaItem() }, queue.index, queue.positionMs)
            }
        }
    }

    suspend fun playLibraryFrom(trackId: Long): Boolean {
        val tracks = library.tracks()
        val start: Int
        val items: List<MediaItem>
        withContext(Dispatchers.Default) {
            start = tracks.indexOfFirst { it.id == trackId }
            items = if (start < 0) emptyList() else tracks.map { it.toMediaItem() }
        }
        if (items.isEmpty()) return false
        player.setMediaItems(items, start, 0L)
        if (player.shuffleModeEnabled) shuffleFromCurrent()
        player.prepare()
        player.play()
        return true
    }

    /** Media items for ids sent by a controller. Null if any id is unknown. */
    suspend fun resolve(requested: List<MediaItem>): List<MediaItem>? {
        val wanted = requested.map { it.mediaId.toLongOrNull() ?: return null }
        val ids = wanted.toHashSet()
        val found = library.tracks().filter { it.id in ids }.associateBy { it.id }
        return wanted.map { found[it]?.toMediaItem() ?: return null }
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled) shuffleFromCurrent()
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        val wasEmpty = itemCount == 0
        itemCount = timeline.windowCount
        // Covers queues Media3 sets itself after onPlaybackResumption.
        if (wasEmpty && itemCount > 0 && player.shuffleModeEnabled) shuffleFromCurrent()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) skipPolicy.onPlaybackStarted()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!skipPolicy.shouldSkip(error.errorCode, player.hasNextMediaItem())) return
        onTrackSkipped(player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty())
        player.seekToNextMediaItem()
        player.prepare()
    }

    fun saveNow() = saver.saveProgress()

    private fun shuffleFromCurrent() {
        val count = player.mediaItemCount
        val current = player.currentMediaItemIndex
        if (count == 0 || current == C.INDEX_UNSET) return
        player.setShuffleOrder(DefaultShuffleOrder(shuffledFrom(count, current), Random.nextLong()))
    }
}
