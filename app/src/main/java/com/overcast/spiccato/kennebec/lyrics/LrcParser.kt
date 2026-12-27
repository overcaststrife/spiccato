package com.overcast.spiccato.kennebec.lyrics

/**
 * Line-level LRC parser. It never throws: malformed lines are skipped, and text without a single
 * valid timestamp is returned as [Lyrics.Plain].
 *
 * Supports `[mm:ss]`, `[mm:ss.x]`, `[mm:ss.xx]`, `[mm:ss.xxx]` (and `:` as the fraction separator),
 * several timestamps on one line, and `[offset:±ms]`. Word-level `<mm:ss.xx>` tags are removed.
 */
object LrcParser {

    private const val MAX_LINES = 10_000
    private val HEADER_KEYS =
        setOf("ti", "ar", "al", "au", "lr", "by", "re", "ve", "la", "id", "tool", "length", "offset")
    private const val MAX_OFFSET_MS = 10 * 60 * 1000L

    fun parse(text: String): Lyrics {
        val synced = ArrayList<LyricLine>()
        val plain = ArrayList<String>()
        val stamps = ArrayList<Long>(4)
        var offsetMs = 0L

        text.lineSequence().take(MAX_LINES).forEach { raw ->
            val line = raw.trim { it.isWhitespace() || it == '\uFEFF' || it == '\u0000' }
            stamps.clear()
            var cursor = 0
            var isHeader = false
            while (cursor < line.length && line[cursor] == '[') {
                val close = line.indexOf(']', cursor)
                if (close < 0) break
                val stamp = parseTimestamp(line, cursor + 1, close)
                if (stamp >= 0) {
                    stamps += stamp
                } else {
                    if (stamps.isEmpty()) {
                        val tag = line.substring(cursor + 1, close)
                        parseOffset(tag)?.let { offsetMs = it }
                        isHeader = isHeaderTag(tag)
                    }
                    break
                }
                cursor = close + 1
                while (cursor < line.length && line[cursor].isWhitespace()) cursor++
            }

            if (stamps.isNotEmpty()) {
                val lyric = stripWordTimings(line.substring(cursor)).trim()
                for (stamp in stamps) synced += LyricLine(stamp, lyric)
            } else if (!isHeader) {
                plain += line
            }
        }

        if (synced.any { it.text.isNotEmpty() }) {
            // A positive offset means the lyrics should appear earlier.
            val shifted = if (offsetMs == 0L) synced else synced.map {
                it.copy(startMs = (it.startMs - offsetMs).coerceAtLeast(0L))
            }
            return Lyrics.Synced(shifted.sortedBy { it.startMs })
        }
        val body = plain.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
        return if (body.isEmpty()) Lyrics.None else Lyrics.Plain(body)
    }

    /** Parses `mm:ss` with an optional fraction in `line[start, end)`. Returns -1 if it isn't a timestamp. */
    private fun parseTimestamp(line: String, start: Int, end: Int): Long {
        var i = start
        while (i < end && line[i] == ' ') i++

        var minutes = 0L
        var digits = 0
        while (i < end && line[i].isAsciiDigit()) {
            minutes = minutes * 10 + (line[i] - '0')
            if (++digits > 4) return -1
            i++
        }
        if (digits == 0 || i >= end || line[i] != ':') return -1
        i++

        var seconds = 0L
        digits = 0
        while (i < end && line[i].isAsciiDigit()) {
            seconds = seconds * 10 + (line[i] - '0')
            if (++digits > 2) return -1
            i++
        }
        if (digits == 0 || seconds > 59) return -1

        var millis = 0L
        if (i < end && (line[i] == '.' || line[i] == ':' || line[i] == ',')) {
            i++
            var scale = 100L
            digits = 0
            while (i < end && line[i].isAsciiDigit()) {
                millis += (line[i] - '0') * scale
                scale /= 10
                digits++
                i++
            }
            if (digits == 0) return -1
        }
        while (i < end && line[i] == ' ') i++
        if (i != end) return -1
        return minutes * 60_000 + seconds * 1_000 + millis
    }

    private fun parseOffset(tag: String): Long? {
        if (!tag.trimStart().startsWith("offset:", ignoreCase = true)) return null
        val value = tag.substringAfter(':').trim().removePrefix("+").toLongOrNull() ?: return null
        return value.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
    }

    /** `[ti:Title]` or `[offset:500]`, but not section labels such as `[Chorus: x2]`. */
    private fun isHeaderTag(tag: String): Boolean =
        tag.startsWith('#') || (':' in tag && tag.substringBefore(':').trim().lowercase() in HEADER_KEYS)

    private fun stripWordTimings(text: String): String {
        if ('<' !in text) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '<') {
                val close = text.indexOf('>', i)
                if (close > 0 && parseTimestamp(text, i + 1, close) >= 0) {
                    i = close + 1
                    // "<00:01.00> Hello <00:01.50> world" would otherwise leave doubled spaces.
                    if (out.isEmpty() || out.last() == ' ') while (i < text.length && text[i] == ' ') i++
                    continue
                }
            }
            out.append(text[i])
            i++
        }
        return out.toString()
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'
}
