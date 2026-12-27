package com.overcast.spiccato.kennebec.lyrics

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    private fun synced(text: String) = LrcParser.parse(text) as Lyrics.Synced
    private fun starts(text: String) = synced(text).lines.map { it.startMs }

    @Test
    fun `reads two and three digit fractions`() {
        assertEquals(listOf(12_340L, 72_345L), starts("[00:12.34]a\n[01:12.345]b"))
    }

    @Test
    fun `reads other common timestamp shapes`() {
        assertEquals(listOf(5_000L, 6_500L, 7_250L, 6_000_000L), starts("[0:05]a\n[00:06.5]b\n[00:07:25]c\n[100:00.00]d"))
    }

    @Test
    fun `expands repeated timestamps and sorts`() {
        val lines = synced("[00:30.00][00:10.00] Chorus\n[00:20.00]Verse").lines
        assertEquals(listOf("Chorus", "Verse", "Chorus"), lines.map { it.text })
        assertEquals(listOf(10_000L, 20_000L, 30_000L), lines.map { it.startMs })
    }

    @Test
    fun `positive offset shows lyrics earlier and never goes below zero`() {
        assertEquals(listOf(0L, 9_500L), starts("[offset:+500]\n[00:00.20]a\n[00:10.00]b"))
        assertEquals(listOf(10_500L), starts("[offset: -500]\n[00:10.00]b"))
    }

    @Test
    fun `offset applies wherever it appears and malformed ones are ignored`() {
        assertEquals(listOf(9_000L), starts("[00:10.00]b\n[OFFSET:1000]"))
        assertEquals(listOf(10_000L), starts("[offset:abc]\n[00:10.00]b"))
        assertEquals(listOf(10_000L), starts("[offset:]\n[00:10.00]b"))
    }

    @Test
    fun `skips malformed lines without losing good ones`() {
        val text = "[00:99.00]bad\n[xx:10.00]bad\n[00:10.00\n[]\n[[[\n[:]\n[00:]\n[00:1a.00]\n[00:10.]\n[00:11.00]good"
        assertEquals(listOf(LyricLine(11_000L, "good")), synced(text).lines)
    }

    @Test
    fun `handles byte order mark, windows line endings and word timings`() {
        val lines = synced("\uFEFF[ti:Song]\r\n[00:01.00]<00:01.00> Hello <00:01.50> world\r\n").lines
        assertEquals(listOf(LyricLine(1_000L, "Hello world")), lines)
    }

    @Test
    fun `keeps text that only looks like a tag`() {
        assertEquals("a < b > c", synced("[00:01.00]a < b > c").lines.single().text)
        assertEquals(Lyrics.Plain(listOf("[Chorus: x2]", "la la")), LrcParser.parse("[Chorus: x2]\nla la"))
    }

    @Test
    fun `falls back to plain text, then to none`() {
        assertEquals(Lyrics.Plain(listOf("one", "", "two")), LrcParser.parse("[ar:Someone]\n\none\n\ntwo\n\n"))
        assertEquals(Lyrics.None, LrcParser.parse(""))
        assertEquals(Lyrics.None, LrcParser.parse("[ti:Title]\n[ar:Artist]\n"))
        assertEquals(Lyrics.None, LrcParser.parse("[00:01.00]\n[00:02.00]"))
    }

    @Test
    fun `never throws on garbage`() {
        val alphabet = "[]<>:.,0123456789 \n\r-+offsetéあ\u0000"
        val random = Random(42)
        repeat(20_000) {
            LrcParser.parse(String(CharArray(random.nextInt(60)) { alphabet[random.nextInt(alphabet.length)] }))
        }
    }

    @Test
    fun `finds the active line`() {
        val lyrics = synced("[00:01.00]a\n[00:02.00]b\n[00:02.00]c\n[00:03.00]d")
        assertEquals(-1, lyrics.indexAt(999))
        assertEquals(0, lyrics.indexAt(1_000))
        assertEquals(0, lyrics.indexAt(1_999))
        assertEquals(2, lyrics.indexAt(2_000))
        assertEquals(3, lyrics.indexAt(99_000))
        assertTrue(Lyrics.Synced(emptyList()).indexAt(0) == -1)
    }
}
