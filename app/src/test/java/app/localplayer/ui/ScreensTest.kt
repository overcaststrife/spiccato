package app.localplayer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.localplayer.artwork.ArtworkLoader
import app.localplayer.artwork.ArtworkPaletteRepository
import app.localplayer.artwork.ArtworkSeed
import app.localplayer.data.ArtworkKey
import app.localplayer.data.LibraryState
import app.localplayer.data.Track
import app.localplayer.lyrics.LrcParser
import app.localplayer.lyrics.Lyrics
import app.localplayer.lyrics.LyricsResult
import app.localplayer.playback.NowPlaying
import app.localplayer.playback.PlayerState
import app.localplayer.ui.library.LibraryContent
import app.localplayer.ui.player.PlayerActions
import app.localplayer.ui.player.PlayerContent
import app.localplayer.ui.player.QueueContent
import app.localplayer.ui.theme.ArtworkTheme
import app.localplayer.ui.theme.LocalPlayerTheme
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Checks each screen's behaviour and writes a picture of it to `build/screens`. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w393dp-h852dp-xhdpi")
class ScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val loader = ArtworkLoader({ key, size, _ -> cover(key, size) })
    private val calls = mutableListOf<String>()
    private var positionMs = 83_000L

    private val names = listOf(
        "Åskväder" to "Northern Line", "Blue Hour" to "Mira Okafor", "Concrete Garden" to "The Attic Sessions",
        "Drift" to null, "Evening Post, Recorded Live at the Old Observatory" to "Salt & Paper",
        "Ferry Song" to "Northern Line", "Glass Harbour" to "Mira Okafor", "Halfway" to "Salt & Paper",
        "Iron Lung" to "The Attic Sessions", "June, Again" to "Northern Line", "Kite" to "Mira Okafor",
    )
    private val tracks = names.mapIndexed { i, (title, artist) ->
        Track(i.toLong(), title, artist, null, 150_000L + i * 17_000L, ArtworkKey(i % 5L, 1))
    }
    private val playing = PlayerState(
        track = NowPlaying(1, "Blue Hour", "Mira Okafor", null, ArtworkKey(1, 1)),
        durationMs = 227_000, isPlaying = true, playWhenReady = true,
        playbackState = Player.STATE_READY, hasNext = true, shuffle = true,
    )
    private val synced = LrcParser.parse(
        "[01:05.00]The harbour lights come on in rows\n[01:12.00]and every window learns our names\n" +
            "[01:20.00]We were only passing through\n[01:27.00]\n[01:31.00]Blue hour, hold the door\n" +
            "[01:38.00]just a little longer now",
    )

    private fun cover(key: ArtworkKey, size: Int): Bitmap {
        if (key.albumId == 3L) throw IOException("no cover")
        val (background, shape) = listOf(
            0xFF27406B to 0xFFF2A65A, 0xFF7A2E3A to 0xFFF4C9B0, 0xFFE9E2D0 to 0xFF3C6E57, 0L to 0L, 0xFF202020 to 0xFFB0B0B0,
        )[key.albumId.toInt()]
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).run {
                drawColor(background.toInt())
                drawCircle(size * .62f, size * .4f, size * .24f, Paint(1).apply { color = shape.toInt() })
                drawRect(0f, size * .7f, size.toFloat(), size * .74f, Paint().apply { color = shape.toInt() })
            }
        }
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        LocalPlayerTheme { CompositionLocalProvider(LocalArtworkLoader provides loader, content = content) }
    }

    private fun showLibrary(library: LibraryState, player: PlayerState = PlayerState()) = show {
        LibraryContent(
            library, player, SnackbarHostState(),
            onPlay = { calls += "play ${it.id}" }, onTogglePlay = { calls += "toggle" }, onNext = {},
            onOpenPlayer = { calls += "open" }, onRescan = { calls += "rescan" },
        )
    }

    private fun showPlayer(player: PlayerState, lyrics: LyricsUiState? = null) {
        val seed: ArtworkSeed? = player.track?.artwork?.let { runBlocking { ArtworkPaletteRepository(loader).seed(it) } }
        show {
            ArtworkTheme(seed) {
                PlayerContent(
                    player, lyrics, { positionMs }, SnackbarHostState(),
                    PlayerActions({ calls += "toggle" }, {}, {}, { calls += "seek $it" }, {}, {}, {}, {}, {}, {}),
                )
            }
        }
    }

    private fun save(name: String) {
        // Artwork is loaded on real threads, which the test clock doesn't wait for.
        repeat(20) {
            compose.waitForIdle()
            Thread.sleep(10)
        }
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun library() {
        showLibrary(LibraryState.Ready(tracks), playing)
        compose.onNodeWithText("Unknown artist").assertIsDisplayed()
        save("library-light")
        compose.onNodeWithText("Ferry Song").performClick()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("play 5", "toggle"), calls)
    }

    @Test
    @Config(qualifiers = "+night")
    fun libraryDark() {
        showLibrary(LibraryState.Ready(tracks), playing)
        save("library-dark")
    }

    @Test
    fun permission() {
        showLibrary(LibraryState.PermissionRequired)
        compose.onNodeWithText("Allow access").assertIsDisplayed()
        save("permission")
    }

    @Test
    fun emptyAndFailed() {
        showLibrary(LibraryState.Empty)
        save("empty")
        compose.onNodeWithText("Scan again").performClick()
        assertEquals(listOf("rescan"), calls)
    }

    @Test
    fun playerPlaying() {
        showPlayer(playing)
        compose.onNodeWithText("1:23").assertIsDisplayed()
        save("player-light")
        compose.onNodeWithContentDescription("Playback position")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        assertEquals(listOf("seek 113500"), calls)
    }

    @Test
    fun scrubbingSeeksOnceOnRelease() {
        showPlayer(playing.copy(isPlaying = false, playWhenReady = false))
        compose.onNodeWithContentDescription("Playback position").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(width / 4f, 0f))
        }
        save("player-scrubbing")
        assertEquals("nothing seeks during the drag", emptyList<String>(), calls)
        compose.onNodeWithContentDescription("Playback position").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, calls.size)
    }

    @Test
    @Config(qualifiers = "+night")
    fun playerBuffering() {
        showPlayer(
            playing.copy(
                track = playing.track!!.copy(artwork = ArtworkKey(0, 1)),
                isPlaying = false, playbackState = Player.STATE_BUFFERING,
            ),
        )
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Loading").assertIsDisplayed()
        save("player-dark-buffering")
    }

    @Test
    fun playerWithoutTrack() {
        showPlayer(PlayerState())
        compose.onNodeWithText("Nothing playing").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        save("player-nothing")
    }

    @Test
    @Config(qualifiers = "+night")
    fun syncedLyrics() {
        showPlayer(playing.copy(isPlaying = false), LyricsUiState.Loaded(1, LyricsResult(synced)))
        compose.onNodeWithText("We were only passing through").assertIsSelected()
        save("lyrics-dark")
        compose.onNodeWithText("Blue hour, hold the door").performClick()
        assertEquals(listOf("seek 91000"), calls)
    }

    @Test
    fun noLyrics() {
        showPlayer(playing, LyricsUiState.Loaded(1, LyricsResult(Lyrics.None, canAddFolder = true)))
        compose.onNodeWithText("Choose music folder").assertIsDisplayed()
        save("lyrics-none")
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-xhdpi")
    fun landscape() {
        showPlayer(playing)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        save("player-landscape")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-xhdpi", fontScale = 1.5f)
    fun smallScreenWithLargeText() {
        showPlayer(playing)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        save("player-small-large-text")
    }

    @Test
    fun queue() {
        show {
            Surface {
                Column {
                    QueueContent(
                        order = intArrayOf(1, 4, 0, 2),
                        currentIndex = 1,
                        item = { NowPlaying(it.toLong(), names[it].first, names[it].second, null, null) },
                        onPlay = { calls += "play $it" },
                        onRemove = { calls += "remove $it" },
                    )
                }
            }
        }
        save("queue")
        compose.onNodeWithText("Åskväder").performClick()
        compose.onNodeWithContentDescription("Remove Concrete Garden from queue").performClick()
        assertEquals(listOf("play 0", "remove 2"), calls)
    }
}
