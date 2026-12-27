package com.overcast.spiccato.kennebec.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable

@Immutable
data class Track(
    val id: Long,
    val title: String,
    /** Null when the file carries no usable tag; the UI supplies the "unknown" wording. */
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val artwork: ArtworkKey,
) {
    val contentUri: Uri
        get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

/**
 * Identifies one album cover. [version] is the newest modification time among the album's files, so
 * every track of an album shares a key and retagging the album invalidates it.
 */
@Immutable
data class ArtworkKey(val albumId: Long, val version: Long) {

    fun toUri(): Uri = ContentUris.withAppendedId(BASE, albumId).buildUpon()
        .appendQueryParameter(VERSION, version.toString())
        .build()

    companion object {
        private const val VERSION = "v"
        private val BASE: Uri = Uri.parse("content://media/external/audio/albumart")

        fun fromUri(uri: Uri?): ArtworkKey? {
            if (uri == null || uri.authority != BASE.authority || uri.path?.startsWith(BASE.path!!) != true) return null
            val albumId = uri.lastPathSegment?.toLongOrNull() ?: return null
            return ArtworkKey(albumId, uri.getQueryParameter(VERSION)?.toLongOrNull() ?: 0L)
        }
    }
}
