package com.overcast.spiccato.kennebec.ui.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.artwork.ArtworkSize
import com.overcast.spiccato.kennebec.data.LibraryState
import com.overcast.spiccato.kennebec.data.MediaStoreScanner
import com.overcast.spiccato.kennebec.data.Track
import com.overcast.spiccato.kennebec.playback.PlayerState
import com.overcast.spiccato.kennebec.ui.AppViewModel
import com.overcast.spiccato.kennebec.ui.Artwork
import com.overcast.spiccato.kennebec.ui.formatDuration

@Composable
fun LibraryScreen(viewModel: AppViewModel, snackbar: SnackbarHostState, onOpenPlayer: () -> Unit) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val player by viewModel.playerState.collectAsStateWithLifecycle()

    LibraryContent(
        library = library,
        player = player,
        snackbar = snackbar,
        onPlay = { viewModel.player.playLibraryFrom(it.id) },
        onTogglePlay = viewModel.player::togglePlay,
        onNext = viewModel.player::next,
        onOpenPlayer = onOpenPlayer,
        onRescan = viewModel::rescan,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    library: LibraryState,
    player: PlayerState,
    snackbar: SnackbarHostState,
    onPlay: (Track) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenPlayer: () -> Unit,
    onRescan: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.songs)) },
                actions = {
                    if (library is LibraryState.Ready) {
                        IconButton(onClick = onRescan) {
                            Icon(painterResource(R.drawable.ic_refresh_24), stringResource(R.string.scan_again))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (player.track != null) MiniPlayer(player, onTogglePlay, onNext, onOpenPlayer)
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        when (library) {
            is LibraryState.Ready -> TrackList(library.tracks, player.track?.trackId, padding, onPlay)
            LibraryState.PermissionRequired -> PermissionRequest(Modifier.padding(padding), onGranted = onRescan)
            LibraryState.Scanning -> Message(Modifier.padding(padding), title = stringResource(R.string.scanning)) {
                CircularProgressIndicator()
            }
            LibraryState.Empty -> Message(
                Modifier.padding(padding),
                icon = R.drawable.ic_library_music_48,
                title = stringResource(R.string.empty_title),
                body = stringResource(R.string.empty_body),
            ) {
                Button(onRescan) { Text(stringResource(R.string.scan_again)) }
            }
            LibraryState.Failed -> Message(
                Modifier.padding(padding),
                icon = R.drawable.ic_error_48,
                title = stringResource(R.string.failed_title),
                body = stringResource(R.string.failed_body),
            ) {
                Button(onRescan) { Text(stringResource(R.string.scan_again)) }
            }
        }
    }
}

@Composable
private fun TrackList(tracks: List<Track>, currentId: Long?, padding: PaddingValues, onPlay: (Track) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        items(tracks, key = { it.id }, contentType = { "track" }) { track ->
            TrackRow(track, isCurrent = track.id == currentId, onClick = { onPlay(track) })
        }
    }
}

@Composable
private fun TrackRow(track: Track, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Artwork(track.artwork, ArtworkSize.Thumbnail, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(
                track.title.ifBlank { stringResource(R.string.untitled) },
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist ?: stringResource(R.string.unknown_artist),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent) {
            Icon(
                painterResource(R.drawable.ic_graphic_eq_20),
                stringResource(R.string.now_playing),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (track.durationMs > 0) {
            Text(
                remember(track.durationMs) { formatDuration(track.durationMs) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MiniPlayer(player: PlayerState, onTogglePlay: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit) {
    val track = player.track ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.now_playing), onClick = onOpen)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artwork, ArtworkSize.Thumbnail, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    track.title.ifBlank { stringResource(R.string.untitled) },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (player.hasError) stringResource(R.string.playback_error)
                    else track.artist ?: stringResource(R.string.unknown_artist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onTogglePlay) {
                Icon(
                    painterResource(
                        if (player.playWhenReady && !player.hasError) R.drawable.ic_pause_fill_24
                        else R.drawable.ic_play_arrow_fill_24,
                    ),
                    stringResource(if (player.playWhenReady && !player.hasError) R.string.pause else R.string.play),
                )
            }
            IconButton(onNext, enabled = player.hasNext) {
                Icon(painterResource(R.drawable.ic_skip_next_fill_24), stringResource(R.string.next))
            }
        }
    }
}

/**
 * Android stops showing the permission dialog after repeated refusals. That can only be detected
 * from a refused request that allows no rationale, so the settings route appears after that.
 */
@Composable
private fun PermissionRequest(modifier: Modifier, onGranted: () -> Unit) {
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) {
            onGranted()
        } else {
            blocked = activity?.shouldShowRequestPermissionRationale(MediaStoreScanner.AUDIO_PERMISSION) == false
        }
    }
    Message(
        modifier,
        icon = R.drawable.ic_lock_48,
        title = stringResource(R.string.permission_title),
        body = stringResource(if (blocked) R.string.permission_blocked_body else R.string.permission_body),
    ) {
        if (blocked) {
            Button(onClick = {
                activity?.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)),
                )
            }) { Text(stringResource(R.string.permission_settings)) }
        } else {
            Button(onClick = { request.launch(MediaStoreScanner.AUDIO_PERMISSION) }) {
                Text(stringResource(R.string.permission_action))
            }
        }
    }
}

@Composable
private fun Message(
    modifier: Modifier,
    title: String,
    body: String? = null,
    @DrawableRes icon: Int? = null,
    action: @Composable () -> Unit,
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                body,
                Modifier.widthIn(max = 360.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
        action()
    }
}
