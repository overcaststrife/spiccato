package com.overcast.spiccato.kennebec.ui.player

import androidx.media3.common.Player
import com.overcast.spiccato.kennebec.playback.PlayerState

/** Everything the seek bar can look like. Exactly one applies at any time. */
enum class SeekBarPhase { Disabled, Playing, Paused, Buffering, Scrubbing }

/** True while playback wants to advance but has no data. */
val PlayerState.isStalled: Boolean
    get() = playWhenReady && playbackState == Player.STATE_BUFFERING

/**
 * @param stallVisible whether a stall has lasted long enough to show. Short ones, such as after
 *   every seek, would only flicker.
 */
fun seekBarPhase(player: PlayerState, scrubbing: Boolean, stallVisible: Boolean): SeekBarPhase = when {
    player.track == null || player.durationMs <= 0L -> SeekBarPhase.Disabled
    scrubbing -> SeekBarPhase.Scrubbing
    player.hasError -> SeekBarPhase.Paused
    player.isStalled -> if (stallVisible) SeekBarPhase.Buffering else SeekBarPhase.Playing
    player.isPlaying -> SeekBarPhase.Playing
    else -> SeekBarPhase.Paused
}
