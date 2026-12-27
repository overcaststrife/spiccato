package app.localplayer.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/** Private protocol between [PlayerConnection] and [PlaybackService]. */
internal object SessionCommands {
    /**
     * Plays the whole library starting at [ARG_TRACK_ID]. The queue is built inside the service,
     * so thousands of media items never have to be bundled across the session boundary.
     */
    val PlayLibrary = SessionCommand("app.localplayer.PLAY_LIBRARY", Bundle.EMPTY)
    const val ARG_TRACK_ID = "track_id"

    /** Sent to the UI when an unreadable file was skipped. */
    val TrackSkipped = SessionCommand("app.localplayer.TRACK_SKIPPED", Bundle.EMPTY)
    const val ARG_TITLE = "title"
}
