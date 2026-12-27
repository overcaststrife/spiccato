package com.overcast.spiccato.kennebec.lyrics

import androidx.compose.runtime.Immutable

@Immutable
sealed interface Lyrics {
    data object None : Lyrics

    @Immutable
    data class Plain(val lines: List<String>) : Lyrics

    /** Lines sorted by start time. A blank line marks an instrumental gap. */
    @Immutable
    data class Synced(val lines: List<LyricLine>) : Lyrics {

        /** Index of the line being sung at [positionMs], or -1 before the first one. */
        fun indexAt(positionMs: Long): Int {
            var low = 0
            var high = lines.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (lines[middle].startMs <= positionMs) low = middle + 1 else high = middle
            }
            return low - 1
        }
    }
}

@Immutable
data class LyricLine(val startMs: Long, val text: String)
