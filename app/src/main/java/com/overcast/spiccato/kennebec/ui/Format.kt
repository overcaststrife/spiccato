package com.overcast.spiccato.kennebec.ui

/** `m:ss`, or `h:mm:ss` from one hour. Avoids String.format, which is slow in scrolling lists. */
fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = total % 60
    return buildString(8) {
        if (hours > 0) {
            append(hours).append(':')
            if (minutes < 10) append('0')
        }
        append(minutes).append(':')
        if (seconds < 10) append('0')
        append(seconds)
    }
}
