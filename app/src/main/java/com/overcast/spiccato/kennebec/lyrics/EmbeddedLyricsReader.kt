package com.overcast.spiccato.kennebec.lyrics

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

fun interface EmbeddedLyrics {
    /** Raw lyric texts found in the file's tags, in file order. */
    suspend fun read(uri: Uri): List<String>
}

/** Reads lyric tags with Media3's own extractors, so no extra tag library is needed. */
@OptIn(UnstableApi::class)
class EmbeddedLyricsReader(private val context: Context) : EmbeddedLyrics {

    override suspend fun read(uri: Uri): List<String> =
        MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use { retriever ->
            val groups = withTimeoutOrNull(TIMEOUT_MS) { retriever.retrieveTrackGroups().await() }
                ?: return emptyList()
            buildList {
                for (g in 0 until groups.length) {
                    val group = groups[g]
                    for (f in 0 until group.length) {
                        val metadata = group.getFormat(f).metadata ?: continue
                        for (e in 0 until metadata.length()) lyricText(metadata[e])?.let(::add)
                    }
                }
            }
        }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}

private val VORBIS_KEYS = setOf("LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")

@OptIn(UnstableApi::class)
internal fun lyricText(entry: Metadata.Entry): String? = when (entry) {
    // MP3: Media3 has no USLT decoder and hands over the raw frame ("ULT" in ID3v2.2).
    is BinaryFrame -> if (entry.id == "USLT" || entry.id == "ULT") decodeUsltFrame(entry.data) else null
    // MP4 "©lyr" is mapped to a text frame named USLT; some MP3 taggers use a custom TXXX field.
    is TextInformationFrame -> when {
        entry.id == "USLT" -> entry.values.firstOrNull()
        entry.id == "TXXX" && entry.description?.uppercase() in VORBIS_KEYS -> entry.values.firstOrNull()
        else -> null
    }
    is VorbisComment -> if (entry.key.uppercase() in VORBIS_KEYS) entry.value else null
    else -> null
}?.takeIf { it.isNotBlank() && it.length <= MAX_LYRIC_BYTES }
