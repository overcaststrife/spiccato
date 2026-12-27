package com.overcast.spiccato.kennebec

import com.overcast.spiccato.kennebec.data.ArtworkKey
import com.overcast.spiccato.kennebec.data.Track
import com.overcast.spiccato.kennebec.data.TrackSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

fun track(id: Long, title: String = "Track $id", albumId: Long = 1L, durationMs: Long = 3_000L) =
    Track(id, title, "Artist", "Album", durationMs, ArtworkKey(albumId, 1L))

class FakeTrackSource(
    var tracks: List<Track> = emptyList(),
    var permission: Boolean = true,
    var generation: Long? = null,
    var failure: Exception? = null,
) : TrackSource {
    var scans = 0

    override fun hasPermission() = permission
    override suspend fun generation() = generation
    override suspend fun scan(): List<Track> {
        scans++
        failure?.let { throw it }
        return tracks
    }
    override fun changes(): Flow<Unit> = emptyFlow()
}
