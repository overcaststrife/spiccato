package com.overcast.spiccato.kennebec.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.artwork.ArtworkLoader
import com.overcast.spiccato.kennebec.artwork.ArtworkSize
import com.overcast.spiccato.kennebec.data.ArtworkKey

val LocalArtworkLoader = staticCompositionLocalOf<ArtworkLoader> { error("No ArtworkLoader provided") }

/** Decorative: the title next to it already names the album or song. */
@Composable
fun Artwork(key: ArtworkKey?, size: ArtworkSize, modifier: Modifier = Modifier) {
    val loader = LocalArtworkLoader.current
    // A cached cover shows on the first frame. For the large one, the thumbnail stands in meanwhile.
    val initial = key?.let { loader.cached(it, size) ?: loader.cached(it, ArtworkSize.Thumbnail) }?.asImageBitmap()
    val image by produceState<ImageBitmap?>(initial, key, size) {
        value = initial
        if (key != null) value = loader.load(key, size)?.asImageBitmap() ?: initial
    }

    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                painterResource(
                    if (size == ArtworkSize.Full) R.drawable.ic_music_note_48 else R.drawable.ic_music_note_24,
                ),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
