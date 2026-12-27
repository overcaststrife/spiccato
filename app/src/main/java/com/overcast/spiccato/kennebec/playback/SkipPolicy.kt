package com.overcast.spiccato.kennebec.playback

import androidx.media3.common.PlaybackException

/** Decides when to skip an unplayable file, and stops trying when nothing seems to be playable. */
internal class SkipPolicy(private val maxConsecutive: Int = 5) {
    private var consecutive = 0

    fun onPlaybackStarted() {
        consecutive = 0
    }

    fun shouldSkip(errorCode: Int, hasNext: Boolean): Boolean {
        // 2xxx file access, 3xxx container parsing, 4xxx decoding: all specific to this file.
        val fileProblem = errorCode in
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
        if (!fileProblem || !hasNext || consecutive >= maxConsecutive) return false
        consecutive++
        return true
    }
}
