package com.overcast.spiccato.kennebec.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueLogicTest {

    @Test
    fun `shuffle starts with the current track and keeps every other`() {
        for (first in 0 until 20) {
            val order = shuffledFrom(20, first)
            assertEquals(first, order[0])
            assertEquals((0 until 20).toList(), order.sorted())
        }
        assertEquals(0, shuffledFrom(0, 0).size)
    }

    @Test
    fun `gives up after repeated failures and resets on success`() {
        val policy = SkipPolicy(maxConsecutive = 2)
        val broken = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        assertTrue(policy.shouldSkip(broken, hasNext = true))
        assertTrue(policy.shouldSkip(broken, hasNext = true))
        assertFalse(policy.shouldSkip(broken, hasNext = true))
        policy.onPlaybackStarted()
        assertTrue(policy.shouldSkip(broken, hasNext = true))
        assertFalse(policy.shouldSkip(broken, hasNext = false))
        assertFalse(policy.shouldSkip(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, hasNext = true))
        assertFalse(policy.shouldSkip(PlaybackException.ERROR_CODE_REMOTE_ERROR, hasNext = true))
    }
}
