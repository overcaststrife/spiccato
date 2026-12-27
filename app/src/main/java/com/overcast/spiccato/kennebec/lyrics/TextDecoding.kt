package com.overcast.spiccato.kennebec.lyrics

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Generous for text; anything larger is not a lyric file. */
internal const val MAX_LYRIC_BYTES = 512 * 1024

/** Reads at most [limit] bytes, or returns null if the stream is longer than that. */
internal fun InputStream.readAtMost(limit: Int = MAX_LYRIC_BYTES): ByteArray? {
    val out = java.io.ByteArrayOutputStream(8 * 1024)
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > limit) return null
        out.write(buffer, 0, read)
    }
}

/** Decodes by byte-order mark, then strict UTF-8, then Windows-1252, which old LRC files often use. */
internal fun decodeLyricText(bytes: ByteArray): String {
    fun has(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it].toInt() and 0xFF == mark[it] }
    return when {
        has(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        has(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        has(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}

/**
 * Decodes the body of an ID3 `USLT` frame, which Media3 leaves as raw bytes:
 * one encoding byte, a three-letter language, a terminated description, then the lyrics.
 */
internal fun decodeUsltFrame(data: ByteArray): String? {
    if (data.size < 5) return null
    val wide: Boolean
    val charset = when (data[0].toInt()) {
        0 -> { wide = false; Charsets.ISO_8859_1 }
        1 -> { wide = true; Charsets.UTF_16 }
        2 -> { wide = true; Charsets.UTF_16BE }
        3 -> { wide = false; Charsets.UTF_8 }
        else -> return null
    }
    val descriptionStart = 4
    var end = descriptionStart
    if (wide) {
        while (end + 1 < data.size && (data[end].toInt() != 0 || data[end + 1].toInt() != 0)) end += 2
        end += 2
    } else {
        while (end < data.size && data[end].toInt() != 0) end++
        end += 1
    }
    if (end >= data.size) return null
    // Some taggers claim Latin-1 but write UTF-8, so let the detector decide for that case.
    val body = if (charset == Charsets.ISO_8859_1) {
        decodeLyricText(data.copyOfRange(end, data.size))
    } else {
        String(data, end, data.size - end, charset)
    }
    return body.trimEnd('\u0000').takeIf { it.isNotBlank() }
}
