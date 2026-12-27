package com.overcast.spiccato.kennebec.lyrics

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.overcast.spiccato.kennebec.audioFixture
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsSourcesTest {

    private val expected = Lyrics.Synced(listOf(LyricLine(100, "Första raden"), LyricLine(500, "Second line")))

    @Test
    fun `reads lyrics embedded in real files`() = runBlocking {
        val reader = EmbeddedLyricsReader(ApplicationProvider.getApplicationContext())
        for (name in listOf("tagged.mp3", "tagged.m4a", "tagged.flac", "tagged.ogg")) {
            val texts = reader.read(audioFixture(name))
            assertEquals(name, expected, texts.map(LrcParser::parse).firstOrNull())
        }
        assertTrue(reader.read(audioFixture("plain.mp3")).isEmpty())
    }

    @Test
    fun `corrupt file means no lyrics`() = runBlocking {
        val repository = LyricsRepository(
            FakeSidecar(SidecarResult.NotFound),
            EmbeddedLyricsReader(ApplicationProvider.getApplicationContext()),
        )
        assertEquals(LyricsResult(Lyrics.None), repository.load(audioFixture("corrupt.mp3")))
    }

    @Test
    fun `sidecar wins, then embedded synced, then embedded plain`() = runBlocking {
        val uri = Uri.parse("content://x/1")
        val found = SidecarResult.Found("[00:01.00]side".toByteArray())
        suspend fun load(sidecar: SidecarResult, vararg embedded: String) =
            LyricsRepository(FakeSidecar(sidecar), { embedded.toList() }).load(uri)

        assertEquals(Lyrics.Synced(listOf(LyricLine(1000, "side"))), load(found, "[00:02.00]tag").lyrics)
        assertEquals(
            Lyrics.Synced(listOf(LyricLine(2000, "tag"))),
            load(SidecarResult.NotFound, "plain", "[00:02.00]tag").lyrics,
        )
        assertEquals(Lyrics.Plain(listOf("plain")), load(SidecarResult.NotFound, "plain").lyrics)
        assertEquals(LyricsResult(Lyrics.None, canAddFolder = true), load(SidecarResult.NoFolderAccess))
        assertEquals(LyricsResult(Lyrics.None), load(SidecarResult.NotFound))
    }

    @Test
    fun `failing sources never escape`() = runBlocking {
        val repository = LyricsRepository(
            object : SidecarSource {
                override fun grantFolder(treeUri: Uri) = true
                override fun find(trackUri: Uri): SidecarResult = throw SecurityException()
            },
            { throw IOException() },
        )
        assertEquals(Lyrics.None, repository.load(Uri.parse("content://x/1")).lyrics)
    }

    @Test
    fun `addresses the sidecar inside the granted folder only`() {
        val file = AudioFile("external_primary", "Music/Band/Album/", "01. Song.flac")
        val expected = listOf("primary:Music/Band/Album/01. Song.lrc", "primary:Music/Band/Album/01. Song.LRC")
        assertEquals(expected, sidecarDocumentIds("primary:Music", file))
        assertEquals(expected, sidecarDocumentIds("primary:", file))
        assertEquals(expected, sidecarDocumentIds("primary:Music/Band/Album", file))
        assertTrue(sidecarDocumentIds("primary:Mus", file).isEmpty())
        assertTrue(sidecarDocumentIds("1A2B-3C4D:Music", file).isEmpty())
        assertEquals(
            "1A2B-3C4D:song.lrc",
            sidecarDocumentIds("1A2B-3C4D:", AudioFile("1a2b-3c4d", "", "song.mp3")).first(),
        )
    }

    private class FakeSidecar(private val result: SidecarResult) : SidecarSource {
        override fun grantFolder(treeUri: Uri) = true
        override fun find(trackUri: Uri) = result
    }
}
