package com.overcast.spiccato.kennebec.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.IOException
import java.text.Collator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** Where tracks come from. An interface so the repository and service can be tested without MediaStore. */
interface TrackSource {
    fun hasPermission(): Boolean

    /** A value that changes whenever the library may have changed, or null when unsupported. */
    suspend fun generation(): Long?

    /** Reads every track, sorted by title. Throws when the library cannot be read. */
    suspend fun scan(): List<Track>

    fun changes(): Flow<Unit>
}

class MediaStoreScanner(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TrackSource {

    override fun hasPermission(): Boolean =
        context.checkSelfPermission(AUDIO_PERMISSION) == PackageManager.PERMISSION_GRANTED

    override suspend fun generation(): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withContext(io) {
            runCatching { MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL) }.getOrNull()
        }
    }

    override suspend fun scan(): List<Track> = withContext(io) {
        val signal = CancellationSignal()
        val handle = coroutineContext.job.invokeOnCompletion { if (it != null) signal.cancel() }
        try {
            val tracks = context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                PROJECTION,
                "${MediaStore.Audio.Media.IS_MUSIC} != ?",
                arrayOf("0"),
                "${MediaStore.Audio.Media.TITLE} ASC",
                signal,
            )?.use(::readTracks) ?: throw IOException("MediaStore returned no cursor")
            val collator = Collator.getInstance()
            tracks.sortedWith(compareBy(collator) { it.title })
        } finally {
            handle.dispose()
        }
    }

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    companion object {
        val AUDIO_PERMISSION: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

        internal val PROJECTION = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )

        /**
         * Converts rows to tracks. Artist, album and artwork-key instances are shared between rows,
         * so a 10,000-song library doesn't retain 10,000 copies of the same few hundred values.
         */
        internal fun readTracks(cursor: Cursor): List<Track> {
            val albumVersions = HashMap<Long, Long>()
            while (cursor.moveToNext()) {
                val albumId = cursor.getLong(4)
                val modified = cursor.getLong(6)
                val known = albumVersions[albumId]
                if (known == null || modified > known) albumVersions[albumId] = modified
            }

            val strings = HashMap<String, String>()
            val artworkKeys = HashMap<Long, ArtworkKey>(albumVersions.size * 2)
            val tracks = ArrayList<Track>(cursor.count)
            cursor.moveToPosition(-1)
            while (cursor.moveToNext()) {
                val albumId = cursor.getLong(4)
                tracks += Track(
                    id = cursor.getLong(0),
                    title = cursor.getString(1).orEmpty(),
                    artist = strings.shared(cursor.getString(2)),
                    album = strings.shared(cursor.getString(3)),
                    durationMs = cursor.getLong(5).coerceAtLeast(0L),
                    artwork = artworkKeys.getOrPut(albumId) { ArtworkKey(albumId, albumVersions[albumId] ?: 0L) },
                )
            }
            return tracks
        }

        private fun HashMap<String, String>.shared(value: String?): String? {
            if (value.isNullOrBlank() || value == MediaStore.UNKNOWN_STRING) return null
            return getOrPut(value) { value }
        }
    }
}
