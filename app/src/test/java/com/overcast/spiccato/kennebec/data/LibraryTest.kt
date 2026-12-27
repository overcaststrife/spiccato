package com.overcast.spiccato.kennebec.data

import android.database.MatrixCursor
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.overcast.spiccato.kennebec.FakeTrackSource
import com.overcast.spiccato.kennebec.track
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryTest {

    @Test
    fun `maps every outcome to a state`() = runTest {
        val source = FakeTrackSource(permission = false)
        val library = LibraryRepository(source)
        library.refresh()
        assertEquals(LibraryState.PermissionRequired, library.state.value)

        source.permission = true
        source.failure = IOException()
        library.refresh()
        assertEquals(LibraryState.Failed, library.state.value)

        source.failure = null
        library.refresh()
        assertEquals(LibraryState.Empty, library.state.value)

        source.tracks = listOf(track(1))
        library.refresh()
        assertEquals(LibraryState.Ready(listOf(track(1))), library.state.value)

        source.failure = IOException()
        library.refresh()
        assertEquals("keeps the old list", LibraryState.Ready(listOf(track(1))), library.state.value)

        source.failure = SecurityException()
        library.refresh()
        assertEquals(LibraryState.PermissionRequired, library.state.value)
    }

    @Test
    fun `skips the query while the generation is unchanged`() = runTest {
        val source = FakeTrackSource(listOf(track(1)), generation = 5)
        val library = LibraryRepository(source)
        library.refresh()
        library.refresh()
        assertEquals(1, source.scans)
        library.refresh(force = true)
        assertEquals(2, source.scans)
        source.generation = 6
        library.refresh()
        assertEquals(3, source.scans)
    }

    @Test
    fun `scanner cleans tags and shares album data`() {
        val cursor = MatrixCursor(MediaStoreScanner.PROJECTION).apply {
            addRow(arrayOf<Any?>(1L, "A", "Band", "Record", 9L, 1000L, 50L))
            addRow(arrayOf<Any?>(2L, null, "<unknown>", null, 9L, null, 70L))
            addRow(arrayOf<Any?>(3L, "C", "Band", "Record", 9L, 3000L, 60L))
        }
        val (a, b, c) = MediaStoreScanner.readTracks(cursor)
        assertEquals("", b.title)
        assertNull(b.artist)
        assertEquals(0L, b.durationMs)
        assertEquals("newest file in the album", ArtworkKey(9, 70), a.artwork)
        assertSame(a.artwork, c.artwork)
        assertSame(a.artist, c.artist)
    }

    @Test
    fun `artwork key survives a uri round trip`() {
        val key = ArtworkKey(12, 345)
        assertEquals(key, ArtworkKey.fromUri(key.toUri()))
        assertNull(ArtworkKey.fromUri(null))
        assertNull(ArtworkKey.fromUri(android.net.Uri.parse("https://example.com/1")))
    }
}
