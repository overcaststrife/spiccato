package com.overcast.spiccato.kennebec.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.overcast.spiccato.kennebec.data.PlaybackModes
import com.overcast.spiccato.kennebec.data.PlaybackProgress
import com.overcast.spiccato.kennebec.data.PlaybackStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Mirrors the player into [PlaybackStateStore].
 *
 * @param uiScope main-thread scope that ends with the service; reads the player.
 * @param writeScope outlives the service, so a final save on shutdown completes.
 */
internal class PlaybackSaver(
    private val player: Player,
    private val store: PlaybackStateStore,
    private val uiScope: CoroutineScope,
    private val writeScope: CoroutineScope,
) : Player.Listener {

    private var ticker: Job? = null
    private var queueWrite: Job? = null
    private var savedQueue = LongArray(0)

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        val window = Timeline.Window()
        val ids = LongArray(timeline.windowCount) {
            timeline.getWindow(it, window).mediaItem.mediaId.toLongOrNull() ?: -1L
        }
        // Shuffle changes also arrive here, without altering the saved queue.
        if (ids.contentEquals(savedQueue)) return
        savedQueue = ids
        val previous = queueWrite
        queueWrite = writeScope.launch {
            previous?.join()
            store.saveQueue(ids)
        }
        saveProgress()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) = saveProgress()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        ticker?.cancel()
        if (isPlaying) {
            ticker = uiScope.launch {
                while (isActive) {
                    delay(SAVE_INTERVAL_MS)
                    saveProgress()
                }
            }
        } else {
            saveProgress()
        }
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = saveModes()

    override fun onRepeatModeChanged(repeatMode: Int) = saveModes()

    fun saveProgress() {
        val trackId = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val index = player.currentMediaItemIndex
        val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        if (index == C.INDEX_UNSET) return
        writeScope.launch { store.saveProgress(PlaybackProgress(index, trackId, position)) }
    }

    private fun saveModes() {
        val modes = PlaybackModes(player.shuffleModeEnabled, player.repeatMode)
        writeScope.launch { store.saveModes(modes) }
    }

    private companion object {
        const val SAVE_INTERVAL_MS = 10_000L
    }
}
