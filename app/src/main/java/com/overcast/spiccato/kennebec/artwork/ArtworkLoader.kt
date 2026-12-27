package com.overcast.spiccato.kennebec.artwork

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.overcast.spiccato.kennebec.data.ArtworkKey
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

enum class ArtworkSize(val px: Int) {
    /** List rows, the mini player, and palette extraction. */
    Thumbnail(144),

    /** The player screen and the media notification. */
    Full(640),
}

/** Decodes one cover at roughly the requested size, or returns null when the album has none. */
fun interface ArtworkSource {
    @Throws(IOException::class)
    fun load(key: ArtworkKey, sizePx: Int, signal: CancellationSignal): Bitmap?
}

/** MediaStore decodes at the target size and keeps its own disk cache, so none is needed here. */
class MediaStoreArtworkSource(private val resolver: ContentResolver) : ArtworkSource {
    override fun load(key: ArtworkKey, sizePx: Int, signal: CancellationSignal): Bitmap {
        val album = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, key.albumId)
        return resolver.loadThumbnail(album, Size(sizePx, sizePx), signal)
    }
}

/** Memory-cached artwork loading with bounded parallelism, so fast scrolling can't flood a slow device. */
class ArtworkLoader(
    private val source: ArtworkSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(3),
    cacheBytes: Int = defaultCacheBytes(),
) {
    private data class CacheKey(val artwork: ArtworkKey, val size: ArtworkSize)

    private val bitmaps = object : LruCache<CacheKey, Bitmap>(cacheBytes) {
        override fun sizeOf(key: CacheKey, value: Bitmap): Int = value.allocationByteCount
    }

    /** Albums known to have no cover, so they aren't queried again on every scroll. */
    private val missing = LruCache<ArtworkKey, Unit>(512)

    fun cached(key: ArtworkKey, size: ArtworkSize): Bitmap? = bitmaps[CacheKey(key, size)]

    suspend fun load(key: ArtworkKey, size: ArtworkSize): Bitmap? {
        cached(key, size)?.let { return it }
        if (missing[key] != null) return null
        return withContext(dispatcher) {
            // Another request may have finished while this one was queued.
            cached(key, size)?.let { return@withContext it }
            val signal = CancellationSignal()
            val handle = coroutineContext.job.invokeOnCompletion { if (it != null) signal.cancel() }
            try {
                val bitmap = source.load(key, size.px, signal)
                if (bitmap == null) missing.put(key, Unit) else bitmaps.put(CacheKey(key, size), bitmap)
                bitmap
            } catch (_: OperationCanceledException) {
                throw CancellationException("Artwork request cancelled")
            } catch (_: IOException) {
                missing.put(key, Unit)
                null
            } catch (_: SecurityException) {
                null
            } catch (_: RuntimeException) {
                // Corrupt embedded images surface as assorted runtime exceptions from the decoder.
                missing.put(key, Unit)
                null
            } finally {
                handle.dispose()
            }
        }
    }

    fun trim() = bitmaps.trimToSize(bitmaps.maxSize() / 4)

    private companion object {
        fun defaultCacheBytes(): Int =
            (Runtime.getRuntime().maxMemory() / 16).coerceIn(4L shl 20, 24L shl 20).toInt()
    }
}
