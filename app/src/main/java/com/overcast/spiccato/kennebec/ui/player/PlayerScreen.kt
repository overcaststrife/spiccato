package com.overcast.spiccato.kennebec.ui.player

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.artwork.ArtworkSize
import com.overcast.spiccato.kennebec.playback.PlayerState
import com.overcast.spiccato.kennebec.ui.AppViewModel
import com.overcast.spiccato.kennebec.ui.Artwork
import com.overcast.spiccato.kennebec.ui.LyricsUiState
import kotlinx.coroutines.launch

/** What the player screen can ask for. Grouped so the stateless layout stays readable. */
class PlayerActions(
    val togglePlay: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seekTo: (Long) -> Unit,
    val toggleShuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
    val toggleLyrics: () -> Unit,
    val openQueue: () -> Unit,
    val pickLyricsFolder: (Uri) -> Unit,
    val close: () -> Unit,
)

@Composable
fun PlayerScreen(viewModel: AppViewModel, snackbar: SnackbarHostState, onClose: () -> Unit) {
    val player by viewModel.playerState.collectAsStateWithLifecycle()
    val lyricsVisible by viewModel.lyricsVisible.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val unsupportedFolder = stringResource(R.string.lyrics_folder_unsupported)
    val connection = viewModel.player

    PlayerContent(
        player = player,
        lyrics = if (lyricsVisible) lyrics else null,
        position = { connection.positionMs },
        snackbar = snackbar,
        actions = PlayerActions(
            togglePlay = connection::togglePlay,
            next = connection::next,
            previous = connection::previous,
            seekTo = connection::seekTo,
            toggleShuffle = connection::toggleShuffle,
            cycleRepeat = connection::cycleRepeat,
            toggleLyrics = viewModel::toggleLyrics,
            openQueue = { queueOpen = true },
            pickLyricsFolder = { uri ->
                if (!viewModel.grantLyricsFolder(uri)) scope.launch { snackbar.showSnackbar(unsupportedFolder) }
            },
            close = onClose,
        ),
    )
    if (queueOpen) QueueSheet(player, connection, onDismiss = { queueOpen = false })
}

/** @param lyrics null while the artwork is showing instead. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerContent(
    player: PlayerState,
    lyrics: LyricsUiState?,
    position: () -> Long,
    snackbar: SnackbarHostState,
    actions: PlayerActions,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(actions.close) {
                        Icon(
                            painterResource(R.drawable.ic_keyboard_arrow_down_24),
                            stringResource(R.string.close_player),
                        )
                    }
                },
                actions = {
                    IconToggleButton(checked = lyrics != null, onCheckedChange = { actions.toggleLyrics() }) {
                        Icon(
                            painterResource(R.drawable.ic_lyrics_24),
                            stringResource(R.string.lyrics),
                            tint = toggleTint(lyrics != null),
                        )
                    }
                    IconButton(actions.openQueue, enabled = player.track != null) {
                        Icon(painterResource(R.drawable.ic_queue_music_24), stringResource(R.string.queue))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            if (maxWidth > maxHeight) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(player, lyrics, position, actions, Modifier.weight(1f).fillMaxHeight().padding(bottom = 16.dp))
                    Controls(player, position, actions, Modifier.weight(1f))
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Cover(player, lyrics, position, actions, Modifier.weight(1f).fillMaxWidth())
                    Spacer(Modifier.height(24.dp))
                    Controls(player, position, actions, Modifier.widthIn(max = 520.dp))
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun Cover(
    player: PlayerState,
    lyrics: LyricsUiState?,
    position: () -> Long,
    actions: PlayerActions,
    modifier: Modifier,
) {
    Crossfade(lyrics != null, modifier, tween(200), label = "artwork or lyrics") { showLyrics ->
        if (showLyrics) {
            LyricsPane(
                state = lyrics ?: LyricsUiState.Loading,
                player = player,
                position = position,
                onSeek = actions.seekTo,
                onFolderPicked = actions.pickLyricsFolder,
            )
        } else {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Artwork(
                    player.track?.artwork,
                    ArtworkSize.Full,
                    Modifier
                        .widthIn(max = 520.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Composable
private fun Controls(player: PlayerState, position: () -> Long, actions: PlayerActions, modifier: Modifier) {
    Column(modifier) {
        val track = player.track
        Text(
            when {
                track == null -> stringResource(R.string.nothing_playing)
                else -> track.title.ifBlank { stringResource(R.string.untitled) }
            },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            when {
                player.hasError -> stringResource(R.string.playback_error)
                track == null -> ""
                else -> track.artist ?: stringResource(R.string.unknown_artist)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(16.dp))
        SeekBar(player, position, actions.seekTo)
        Spacer(Modifier.height(16.dp))
        Transport(player, actions)
    }
}

@Composable
private fun Transport(player: PlayerState, actions: PlayerActions) {
    val hasTrack = player.track != null
    val pausable = player.playWhenReady && !player.hasError && player.playbackState != Player.STATE_ENDED
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        val shuffleState = stringResource(if (player.shuffle) R.string.on else R.string.off)
        IconButton(actions.toggleShuffle, Modifier.semantics { stateDescription = shuffleState }) {
            Icon(
                painterResource(R.drawable.ic_shuffle_24),
                stringResource(R.string.shuffle),
                tint = toggleTint(player.shuffle),
            )
        }
        IconButton(actions.previous, Modifier.size(56.dp), enabled = hasTrack) {
            Icon(painterResource(R.drawable.ic_skip_previous_fill_48), stringResource(R.string.previous))
        }
        FilledIconButton(actions.togglePlay, Modifier.size(72.dp), enabled = hasTrack, shape = CircleShape) {
            Icon(
                painterResource(if (pausable) R.drawable.ic_pause_fill_48 else R.drawable.ic_play_arrow_fill_48),
                stringResource(if (pausable) R.string.pause else R.string.play),
                Modifier.size(48.dp),
            )
        }
        IconButton(actions.next, Modifier.size(56.dp), enabled = player.hasNext) {
            Icon(painterResource(R.drawable.ic_skip_next_fill_48), stringResource(R.string.next))
        }
        val repeatState = stringResource(
            when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> R.string.repeat_all
                Player.REPEAT_MODE_ONE -> R.string.repeat_one
                else -> R.string.off
            },
        )
        IconButton(actions.cycleRepeat, Modifier.semantics { stateDescription = repeatState }) {
            Icon(
                painterResource(
                    if (player.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one_24
                    else R.drawable.ic_repeat_24,
                ),
                stringResource(R.string.repeat),
                tint = toggleTint(player.repeatMode != Player.REPEAT_MODE_OFF),
            )
        }
    }
}

@Composable
private fun toggleTint(on: Boolean) =
    if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
