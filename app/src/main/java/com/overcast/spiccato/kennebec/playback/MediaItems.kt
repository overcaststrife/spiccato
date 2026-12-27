package com.overcast.spiccato.kennebec.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.overcast.spiccato.kennebec.data.Track
import kotlin.random.Random

@OptIn(UnstableApi::class)
fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(contentUri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setDurationMs(durationMs.takeIf { it > 0 })
            .setArtworkUri(artwork.toUri())
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build(),
    )
    .build()

/**
 * A random order that begins with [first]. ExoPlayer's default order can place the current track
 * anywhere, which would end a shuffled queue early without playing everything.
 */
internal fun shuffledFrom(count: Int, first: Int, random: Random = Random.Default): IntArray {
    val order = IntArray(count) { it }
    order.shuffle(random)
    val position = order.indexOf(first)
    if (position > 0) {
        order[position] = order[0]
        order[0] = first
    }
    return order
}
