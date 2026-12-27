package app.localplayer

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import app.localplayer.artwork.ArtworkLoader
import app.localplayer.artwork.ArtworkPaletteRepository
import app.localplayer.artwork.ArtworkSource
import app.localplayer.artwork.MediaStoreArtworkSource
import app.localplayer.data.LibraryRepository
import app.localplayer.data.MediaStoreScanner
import app.localplayer.data.PlaybackStateStore
import app.localplayer.data.TrackSource
import app.localplayer.lyrics.EmbeddedLyricsReader
import app.localplayer.lyrics.LyricsRepository
import app.localplayer.lyrics.SidecarLocator
import app.localplayer.playback.PlayerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-written dependency graph. The constructor parameters are the seams used by tests. */
@OptIn(UnstableApi::class)
class AppContainer(
    context: Context,
    trackSource: TrackSource = MediaStoreScanner(context),
    artworkSource: ArtworkSource = MediaStoreArtworkSource(context.contentResolver),
    lyricsRepository: LyricsRepository? = null,
    val playbackStore: PlaybackStateStore = PlaybackStateStore(context),
    val playerFactory: (Context) -> ExoPlayer = ::createPlayer,
) {
    /** Outlives screens and the service; used for work such as a final state save. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val library = LibraryRepository(trackSource)
    val artwork = ArtworkLoader(artworkSource)
    val palette = ArtworkPaletteRepository(artwork)
    val lyrics = lyricsRepository
        ?: LyricsRepository(SidecarLocator(context.contentResolver), EmbeddedLyricsReader(context))
    val player = PlayerConnection(context)
}

@OptIn(UnstableApi::class)
private fun createPlayer(context: Context): ExoPlayer =
    ExoPlayer.Builder(context) { handler, _, audioListener, _, _ ->
        // Audio only, so R8 can drop the video, text and image renderers.
        arrayOf(MediaCodecAudioRenderer(context, MediaCodecSelector.DEFAULT, handler, audioListener))
    }.build()
