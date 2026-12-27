package com.overcast.spiccato.kennebec.ui

import androidx.media3.common.Player
import com.overcast.spiccato.kennebec.playback.NowPlaying
import com.overcast.spiccato.kennebec.playback.PlayerState
import com.overcast.spiccato.kennebec.ui.player.SeekBarPhase
import com.overcast.spiccato.kennebec.ui.player.seekBarPhase
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekBarPhaseTest {

    private val ready = PlayerState(
        track = NowPlaying(1, "T", null, null, null),
        durationMs = 1000,
        playbackState = Player.STATE_READY,
    )
    private val playing = ready.copy(isPlaying = true, playWhenReady = true)
    private val stalled = ready.copy(playWhenReady = true, playbackState = Player.STATE_BUFFERING)

    private fun phase(state: PlayerState, scrubbing: Boolean = false, stall: Boolean = false) =
        seekBarPhase(state, scrubbing, stall)

    @Test
    fun `resolves each phase`() {
        assertEquals(SeekBarPhase.Disabled, phase(PlayerState()))
        assertEquals(SeekBarPhase.Disabled, phase(ready.copy(durationMs = 0), scrubbing = true))
        assertEquals(SeekBarPhase.Paused, phase(ready))
        assertEquals(SeekBarPhase.Playing, phase(playing))
        assertEquals("short stalls don't flicker", SeekBarPhase.Playing, phase(stalled))
        assertEquals(SeekBarPhase.Buffering, phase(stalled, stall = true))
        assertEquals("scrubbing wins", SeekBarPhase.Scrubbing, phase(stalled, scrubbing = true, stall = true))
        assertEquals(SeekBarPhase.Paused, phase(stalled.copy(hasError = true), stall = true))
        assertEquals("loading while paused isn't a stall", SeekBarPhase.Paused, phase(stalled.copy(playWhenReady = false)))
    }

    @Test
    fun `formats durations`() {
        assertEquals("0:00", formatDuration(-5))
        assertEquals("3:07", formatDuration(187_999))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
