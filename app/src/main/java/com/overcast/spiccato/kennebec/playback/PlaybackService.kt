package com.overcast.spiccato.kennebec.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.overcast.spiccato.kennebec.App
import com.overcast.spiccato.kennebec.MainActivity
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.artwork.SessionBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private lateinit var engine: PlaybackEngine
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as App).container

        player = container.playerFactory(this).apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus= */ true,
            )
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        engine = PlaybackEngine(
            player = player,
            library = container.library,
            store = container.playbackStore,
            scope = scope,
            writeScope = container.appScope,
            onTrackSkipped = { title ->
                session?.broadcastCustomCommand(
                    SessionCommands.TrackSkipped,
                    Bundle().apply { putString(SessionCommands.ARG_TITLE, title) },
                )
            },
        )
        session = MediaSession.Builder(this, player)
            .setCallback(Callback())
            .setBitmapLoader(CacheBitmapLoader(SessionBitmapLoader(scope, container.artwork)))
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    MainActivity.openPlayerIntent(this),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_music_note_24)
            },
        )
        scope.launch { engine.restore() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        engine.saveNow()
        // The default keeps music that is playing and stops the service otherwise.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        engine.saveNow()
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private inner class Callback : MediaSession.Callback {

        private var pendingPlay: Job? = null

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            if (controller.packageName != packageName) return super.onConnect(session, controller)
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(SessionCommands.PlayLibrary)
                        .add(SessionCommands.TrackSkipped)
                        .build(),
                )
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> = scope.future {
            if (customCommand != SessionCommands.PlayLibrary) {
                return@future SessionResult(SessionError.ERROR_NOT_SUPPORTED)
            }
            // Only the latest tap matters if the library is still loading.
            pendingPlay?.cancel()
            pendingPlay = coroutineContext[Job]
            val played = engine.playLibraryFrom(args.getLong(SessionCommands.ARG_TRACK_ID, -1L))
            SessionResult(if (played) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
        }

        /**
         * Local uris are stripped from items sent by controllers, so look them up by id. This also
         * keeps other apps from making this process open arbitrary uris.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future {
            engine.resolve(mediaItems) ?: throw UnsupportedOperationException("Unknown media id")
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            engine.savedItems() ?: throw UnsupportedOperationException("Nothing to resume")
        }
    }
}
