package com.overcast.spiccato.kennebec.lyrics

import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * @property canAddFolder true when a sidecar might exist in a folder the app can't read yet, so
 *   offering the folder picker makes sense.
 */
@Immutable
data class LyricsResult(val lyrics: Lyrics, val canAddFolder: Boolean = false)

/** Resolves lyrics in order: sidecar file, embedded synced, embedded plain, none. */
class LyricsRepository(
    private val sidecar: SidecarSource,
    private val embedded: EmbeddedLyrics,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val cache = LruCache<Uri, LyricsResult>(16)

    fun grantFolder(treeUri: Uri): Boolean = sidecar.grantFolder(treeUri).also { if (it) cache.evictAll() }

    suspend fun load(trackUri: Uri): LyricsResult {
        cache[trackUri]?.let { return it }
        val result = withContext(io) { resolve(trackUri) }
        // A miss isn't cached, so a file added later is picked up the next time the track plays.
        if (result.lyrics != Lyrics.None) cache.put(trackUri, result)
        return result
    }

    private suspend fun resolve(trackUri: Uri): LyricsResult {
        val file = orNull { sidecar.find(trackUri) }
        if (file is SidecarResult.Found) {
            val lyrics = LrcParser.parse(decodeLyricText(file.bytes))
            if (lyrics != Lyrics.None) return LyricsResult(lyrics)
        }
        val canAddFolder = file == SidecarResult.NoFolderAccess
        val candidates = orNull { embedded.read(trackUri) }.orEmpty().map(LrcParser::parse)
        val best = candidates.firstOrNull { it is Lyrics.Synced }
            ?: candidates.firstOrNull { it is Lyrics.Plain }
            ?: Lyrics.None
        return LyricsResult(best, canAddFolder)
    }

    /** Lyrics are optional: an unreadable file means "no lyrics", never a crash. */
    private inline fun <T> orNull(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
