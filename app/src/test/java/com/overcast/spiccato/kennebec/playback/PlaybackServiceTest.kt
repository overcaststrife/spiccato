package com.overcast.spiccato.kennebec.playback

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.annotation.OptIn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSessionService
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.common.util.Clock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.overcast.spiccato.kennebec.App
import com.overcast.spiccato.kennebec.AppContainer
import com.overcast.spiccato.kennebec.FakeTrackSource
import com.overcast.spiccato.kennebec.MainActivity
import com.overcast.spiccato.kennebec.audioFixture
import com.overcast.spiccato.kennebec.data.PlaybackProgress
import com.overcast.spiccato.kennebec.data.PlaybackStateStore
import com.overcast.spiccato.kennebec.data.Track
import com.overcast.spiccato.kennebec.track
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/** Drives the real service, session, controller and ExoPlayer with short audio files. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {

    private val app: App = ApplicationProvider.getApplicationContext()
    private val tracks = (1L..4L).map { track(it) }
    private val connection get() = app.container.player
    private val state get() = connection.state.value
    private var service: ServiceController<PlaybackService>? = null

    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var store: PlaybackStateStore

    @Before
    fun setUp() {
        Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        store = PlaybackStateStore(
            PreferenceDataStoreFactory.create { File(folder.root, "playback.preferences_pb") },
            File(folder.root, "queue.bin"),
        )
        newProcess()
        tracks.forEach { serve(it, "tone.wav") }
    }

    @After
    fun tearDown() = stop()

    /** A new container has no in-memory state, like a freshly started process. */
    private fun newProcess() {
        app.container = AppContainer(
            app,
            trackSource = FakeTrackSource(tracks),
            artworkSource = { _, _, _ -> throw IOException() },
            playbackStore = store,
            playerFactory = { context: Context ->
                TestExoPlayerBuilder(context).setClock(Clock.DEFAULT).build()
            },
        )
    }

    private fun serve(track: Track, fixture: String) {
        FakeMediaProvider.files[track.id] = File(audioFixture(fixture).path!!)
    }

    private fun start() {
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val binder = service!!.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE))
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java),
            binder,
        )
        connection.connect()
        awaitUntil("connected") { state.queueVersion > 0 }
    }

    private fun stop() {
        connection.disconnect()
        service?.destroy()
        service = null
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun awaitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 8_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out waiting for: $what. State: $state" }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
            Thread.sleep(5)
        }
    }

    @Test
    fun `plays the library from the tapped track`() {
        start()
        connection.playLibraryFrom(2)
        awaitUntil("playing") { state.isPlaying }
        assertEquals(2L, state.track?.trackId)
        assertEquals(listOf(0, 1, 2, 3), connection.queueOrder().toList())

        connection.next()
        awaitUntil("next") { state.track?.trackId == 3L }
        connection.togglePlay()
        awaitUntil("paused") { !state.isPlaying }
        connection.seekTo(1_500)
        awaitUntil("seeked") { connection.positionMs == 1_500L }
        connection.previous()
        connection.playQueueItem(3)
        awaitUntil("jumped") { state.track?.trackId == 4L && !state.hasNext }
        connection.removeQueueItem(0)
        awaitUntil("removed") { connection.queueOrder().size == 3 }
        assertEquals(4L, state.track?.trackId)
    }

    @Test
    fun `restores queue, track and position paused in a new process`() {
        start()
        connection.toggleShuffle()
        connection.cycleRepeat()
        connection.playLibraryFrom(3)
        awaitUntil("playing") { state.isPlaying }
        connection.togglePlay()
        awaitUntil("paused") { !state.isPlaying }
        connection.seekTo(1_200)
        awaitUntil("saved") {
            runBlocking { store.load() }?.progress == PlaybackProgress(2, 3, 1_200)
        }
        stop()

        newProcess()
        start()
        awaitUntil("restored") { state.track?.trackId == 3L }
        assertEquals(1_200L, connection.positionMs)
        assertEquals(4, connection.queueOrder().size)
        awaitUntil("current first, so shuffle plays everything") { connection.queueOrder().first() == 2 }
        assertFalse(state.playWhenReady)
        assertTrue(state.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, state.repeatMode)

        connection.togglePlay()
        awaitUntil("resumed") { state.isPlaying }
        assertEquals(3L, state.track?.trackId)
        assertTrue(connection.positionMs >= 1_200L)
    }

    @Test
    fun `skips an unreadable file and carries on`() {
        serve(tracks[1], "corrupt.mp3")
        start()
        connection.playLibraryFrom(2)
        awaitUntil("skipped") { state.track?.trackId == 3L && state.isPlaying }
        assertFalse(state.hasError)
    }

    @Test
    fun `stops instead of looping when nothing is playable`() {
        tracks.forEach { serve(it, "corrupt.mp3") }
        start()
        connection.cycleRepeat() // repeat all, so there is always a next track
        connection.playLibraryFrom(1)
        awaitUntil("error") { state.hasError }
        assertFalse(state.isPlaying)
    }

    @Test
    fun `runs in the foreground with a notification while playing`() {
        start()
        connection.playLibraryFrom(1)
        awaitUntil("playing") { state.isPlaying }
        awaitUntil("foreground") { shadowOf(service!!.get()).lastForegroundNotification != null }
        connection.disconnect()
        idle()
        assertTrue("keeps playing without the UI", service!!.get().sessions.single().player.isPlaying)
    }

    @Test
    fun `whole app plays a song and shows it on the player screen`() {
        val service = Robolectric.buildService(PlaybackService::class.java).create().also { service = it }
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java),
            service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Track 2").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Track 2").performClick()
            awaitUntil("playing") { state.isPlaying && state.track?.trackId == 2L }
            compose.onNodeWithContentDescription("Pause").performClick()
            awaitUntil("paused") { !state.isPlaying }
        }
        // Tapping the media notification opens the player directly.
        ActivityScenario.launch<MainActivity>(MainActivity.openPlayerIntent(app)).use {
            awaitUntil("reconnected") { state.track?.trackId == 2L }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("Close player").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Track 2").assertIsDisplayed()
            compose.onNodeWithContentDescription("Lyrics").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("No lyrics for this song").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Queue").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Track 4").fetchSemanticsNodes().isNotEmpty() }
        }
    }
}

/** Stands in for MediaStore's file access. */
class FakeMediaProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "audio/*"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(files.getValue(uri.lastPathSegment!!.toLong()), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0

    companion object {
        val files = HashMap<Long, File>()
    }
}
