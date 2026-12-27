package com.overcast.spiccato.kennebec.data

import android.content.Context
import android.util.AtomicFile
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore("playback")

data class PlaybackProgress(
    val index: Int,
    val trackId: Long,
    val positionMs: Long,
)

data class PlaybackModes(val shuffle: Boolean = false, val repeatMode: Int = 0)

data class SavedPlayback(
    val queue: LongArray,
    val progress: PlaybackProgress?,
) {
    override fun equals(other: Any?): Boolean =
        other is SavedPlayback && queue.contentEquals(other.queue) && progress == other.progress

    override fun hashCode(): Int = 31 * queue.contentHashCode() + progress.hashCode()
}

/**
 * Persists what is needed to resume playback after process death.
 *
 * The queue can hold thousands of ids and rarely changes, while progress is a few numbers written
 * every few seconds. They are stored separately so saving progress never rewrites the queue.
 */
class PlaybackStateStore(
    private val dataStore: DataStore<Preferences>,
    queueFile: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context) : this(context.playbackDataStore, File(context.filesDir, "queue.bin"))

    private val queueFile = AtomicFile(queueFile)
    private val queueLock = Mutex()

    suspend fun load(): SavedPlayback? {
        val queue = queueLock.withLock { withContext(io) { readQueue() } } ?: return null
        if (queue.isEmpty()) return null
        val prefs = preferences()
        val trackId = prefs?.get(TRACK_ID)
        val progress = if (trackId == null) null else PlaybackProgress(
            index = prefs[INDEX] ?: 0,
            trackId = trackId,
            positionMs = prefs[POSITION] ?: 0L,
        )
        return SavedPlayback(queue, progress)
    }

    suspend fun loadModes(): PlaybackModes {
        val prefs = preferences() ?: return PlaybackModes()
        return PlaybackModes(prefs[SHUFFLE] ?: false, prefs[REPEAT] ?: 0)
    }

    suspend fun saveQueue(trackIds: LongArray) = queueLock.withLock {
        withContext(io) { writeQueue(trackIds) }
    }

    suspend fun saveProgress(progress: PlaybackProgress) = editSafely {
        it[INDEX] = progress.index
        it[TRACK_ID] = progress.trackId
        it[POSITION] = progress.positionMs
    }

    suspend fun saveModes(modes: PlaybackModes) = editSafely {
        it[SHUFFLE] = modes.shuffle
        it[REPEAT] = modes.repeatMode
    }

    private suspend fun preferences(): Preferences? = try {
        dataStore.data.first()
    } catch (_: IOException) {
        null
    }

    private suspend fun editSafely(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            dataStore.edit { block(it) }
        } catch (_: IOException) {
            // Losing a progress update (full disk, for example) must not interrupt playback.
        }
    }

    private fun readQueue(): LongArray? = try {
        DataInputStream(queueFile.openRead().buffered()).use { input ->
            if (input.readInt() != FORMAT) return null
            val count = input.readInt()
            if (count !in 0..MAX_QUEUE) return null
            LongArray(count) { input.readLong() }
        }
    } catch (_: IOException) {
        null
    }

    private fun writeQueue(trackIds: LongArray) {
        val stream = try {
            queueFile.startWrite()
        } catch (_: IOException) {
            return
        }
        try {
            val output = DataOutputStream(stream.buffered())
            output.writeInt(FORMAT)
            output.writeInt(trackIds.size)
            for (id in trackIds) output.writeLong(id)
            output.flush()
            queueFile.finishWrite(stream)
        } catch (_: IOException) {
            queueFile.failWrite(stream)
        }
    }

    private companion object {
        const val FORMAT = 1
        const val MAX_QUEUE = 1_000_000
        val INDEX = intPreferencesKey("index")
        val TRACK_ID = longPreferencesKey("track_id")
        val POSITION = longPreferencesKey("position_ms")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT = intPreferencesKey("repeat")
    }
}

/** A queue whose tracks all still exist, ready to hand to the player. */
data class RestoredQueue(val tracks: List<Track>, val index: Int, val positionMs: Long)

/**
 * Matches a saved queue against the current library. Deleted tracks are dropped; if the current
 * track itself is gone, playback resumes at the start of the next surviving one.
 */
fun SavedPlayback.restoreFrom(library: List<Track>): RestoredQueue? {
    val byId = HashMap<Long, Track>(library.size * 2)
    for (track in library) byId[track.id] = track

    // The queue and progress are written separately, so the index may be stale. Trust the id.
    val savedIndex = when {
        progress == null -> 0
        queue.getOrNull(progress.index) == progress.trackId -> progress.index
        else -> queue.indexOf(progress.trackId)
    }
    val tracks = ArrayList<Track>(queue.size)
    var index = 0
    var positionMs = 0L
    for (i in queue.indices) {
        val track = byId[queue[i]]
        if (i == savedIndex) {
            index = tracks.size
            if (track != null) positionMs = progress?.positionMs?.coerceAtLeast(0L) ?: 0L
        }
        if (track != null) tracks += track
    }
    if (tracks.isEmpty()) return null
    if (index > tracks.lastIndex) index = 0
    return RestoredQueue(tracks, index, positionMs)
}
