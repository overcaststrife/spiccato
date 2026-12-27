package com.overcast.spiccato.kennebec.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.overcast.spiccato.kennebec.track
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackStateTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val library = (1L..4L).map { track(it) }

    private fun restore(queue: LongArray, progress: PlaybackProgress?) =
        SavedPlayback(queue, progress).restoreFrom(library)

    @Test
    fun `store round trips and tolerates a damaged queue file`() = runBlocking {
        val file = File(folder.root, "queue.bin")
        val store = PlaybackStateStore(
            PreferenceDataStoreFactory.create { File(folder.root, "p.preferences_pb") },
            file,
        )
        assertNull(store.load())
        store.saveQueue(longArrayOf(3, 1, 2))
        store.saveProgress(PlaybackProgress(1, 1L, 1234L))
        store.saveModes(PlaybackModes(true, 2))
        assertEquals(SavedPlayback(longArrayOf(3, 1, 2), PlaybackProgress(1, 1L, 1234L)), store.load())
        assertEquals(PlaybackModes(true, 2), store.loadModes())

        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0))
        assertNull(store.load())
    }

    @Test
    fun `restores track and position`() {
        val restored = restore(longArrayOf(2, 3, 4), PlaybackProgress(1, 3, 900))!!
        assertEquals(1, restored.index)
        assertEquals(900L, restored.positionMs)
    }

    @Test
    fun `drops deleted tracks and shifts the index`() {
        val restored = restore(longArrayOf(99, 2, 98, 3), PlaybackProgress(3, 3, 900))!!
        assertEquals(listOf(2L, 3L), restored.tracks.map { it.id })
        assertEquals(1, restored.index)
        assertEquals(900L, restored.positionMs)
    }

    @Test
    fun `starts the next track from zero when the current one is gone`() {
        val restored = restore(longArrayOf(1, 99, 3), PlaybackProgress(1, 99, 900))!!
        assertEquals(3L, restored.tracks[restored.index].id)
        assertEquals(0L, restored.positionMs)
        assertEquals(0, restore(longArrayOf(1, 99), PlaybackProgress(1, 99, 900))!!.index)
    }

    @Test
    fun `trusts the track id over a stale index`() {
        val restored = restore(longArrayOf(4, 3, 2), PlaybackProgress(0, 2, 900))!!
        assertEquals(2, restored.index)
        assertEquals(900L, restored.positionMs)
        assertNull(restore(longArrayOf(98, 99), null))
    }
}
