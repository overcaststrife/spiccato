package com.overcast.spiccato.kennebec.artwork

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.overcast.spiccato.kennebec.data.ArtworkKey
import com.google.common.util.concurrent.ListenableFuture
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future

/** Feeds the media notification from the same cache as the UI. */
@OptIn(UnstableApi::class)
class SessionBitmapLoader(
    private val scope: CoroutineScope,
    private val loader: ArtworkLoader,
) : BitmapLoader {

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future(Dispatchers.Default) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        options.inSampleSize = sampleSize(options.outWidth, options.outHeight, ArtworkSize.Full.px)
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: throw IOException("Undecodable artwork")
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future {
        val key = ArtworkKey.fromUri(uri) ?: throw IOException("Unsupported artwork uri")
        loader.load(key, ArtworkSize.Full) ?: throw IOException("No artwork")
    }
}

/** Largest power of two that keeps both dimensions at or above [target]. */
internal fun sampleSize(width: Int, height: Int, target: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
    return sample
}
