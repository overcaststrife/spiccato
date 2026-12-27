package com.overcast.spiccato.kennebec.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextDecodingTest {
    private val text = "Größe あ"

    @Test
    fun `detects encodings`() {
        assertEquals(text, decodeLyricText(text.toByteArray()))
        assertEquals(text, decodeLyricText(byteArrayOf(-17, -69, -65) + text.toByteArray()))
        assertEquals(text, decodeLyricText(byteArrayOf(-1, -2) + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(text, decodeLyricText(byteArrayOf(-2, -1) + text.toByteArray(Charsets.UTF_16BE)))
        assertEquals("Größe", decodeLyricText("Größe".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("", decodeLyricText(ByteArray(0)))
    }

    @Test
    fun `decodes every USLT encoding`() {
        val lang = "eng".toByteArray()
        assertEquals("Hi é", decodeUsltFrame(byteArrayOf(0) + lang + "d\u0000Hi é".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(text, decodeUsltFrame(byteArrayOf(3) + lang + "\u0000$text\u0000".toByteArray()))
        assertEquals(text, decodeUsltFrame(byteArrayOf(2) + lang + "d\u0000$text".toByteArray(Charsets.UTF_16BE)))
        val bom = byteArrayOf(-1, -2)
        val utf16 = byteArrayOf(1) + lang + bom + "d\u0000".toByteArray(Charsets.UTF_16LE) +
            bom + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, decodeUsltFrame(utf16))
    }

    @Test
    fun `rejects truncated USLT frames`() {
        for (encoding in 0..4) for (size in 0..12) {
            decodeUsltFrame(ByteArray(size) { if (it == 0) encoding.toByte() else 1 })
        }
        assertNull(decodeUsltFrame(ByteArray(0)))
        assertNull(decodeUsltFrame(byteArrayOf(0, 1, 1, 1, 0)))
    }

    @Test
    fun `refuses oversized files`() {
        assertNull(ByteArray(101).inputStream().readAtMost(100))
        assertEquals(100, ByteArray(100).inputStream().readAtMost(100)?.size)
    }
}
