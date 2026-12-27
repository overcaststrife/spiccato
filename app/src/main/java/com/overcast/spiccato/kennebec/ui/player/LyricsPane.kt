package com.overcast.spiccato.kennebec.ui.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.lyrics.Lyrics
import com.overcast.spiccato.kennebec.playback.PlayerState
import com.overcast.spiccato.kennebec.ui.LyricsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** How long auto-scroll stays out of the way after the user scrolls by hand. */
private const val MANUAL_SCROLL_HOLD_MS = 3_000L

@Composable
fun LyricsPane(
    state: LyricsUiState,
    player: PlayerState,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    onFolderPicked: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize(), Alignment.Center) {
        when (state) {
            LyricsUiState.Loading -> DelayedProgress()
            is LyricsUiState.Loaded -> when (val lyrics = state.result.lyrics) {
                is Lyrics.Synced -> SyncedLyrics(lyrics, player, position, onSeek)
                is Lyrics.Plain -> PlainLyrics(lyrics)
                Lyrics.None -> NoLyrics(state.result.canAddFolder, onFolderPicked)
            }
        }
    }
}

@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, player: PlayerState, position: () -> Long, onSeek: (Long) -> Unit) {
    val activeIndex = rememberActiveLine(lyrics, player, position)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = activeIndex.coerceAtLeast(0))
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var holdScroll by remember { mutableStateOf(false) }

    LaunchedEffect(dragged) {
        if (dragged) {
            holdScroll = true
        } else if (holdScroll) {
            delay(MANUAL_SCROLL_HOLD_MS)
            holdScroll = false
        }
    }
    LaunchedEffect(lyrics, activeIndex, holdScroll) {
        if (!holdScroll) listState.animateScrollToItem(activeIndex.coerceAtLeast(0))
    }

    BoxWithConstraints {
        // The padding puts the active line a third of the way down and lets the last line reach it.
        val padding = PaddingValues(top = maxHeight / 3, bottom = maxHeight * 2 / 3)
        LazyColumn(Modifier.fillMaxSize(), listState, padding) {
            itemsIndexed(lyrics.lines, contentType = { _, _ -> "line" }) { index, line ->
                val active = index == activeIndex
                val color by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(200),
                    label = "lyric line",
                )
                Text(
                    line.text,
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSeek(line.startMs) }
                        .semantics { selected = active }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                )
            }
        }
    }
}

/**
 * Tracks the current line by sleeping until the next one is due, instead of polling every frame.
 * Any seek, pause or track change restarts it, so the line is right immediately.
 */
@Composable
private fun rememberActiveLine(lyrics: Lyrics.Synced, player: PlayerState, position: () -> Long): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var index by remember(lyrics) { mutableIntStateOf(lyrics.indexAt(position())) }
    LaunchedEffect(lyrics, player.isPlaying, player.positionEpoch, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            index = lyrics.indexAt(position())
            while (isActive && player.isPlaying) {
                val now = position()
                index = lyrics.indexAt(now)
                val next = lyrics.lines.getOrNull(index + 1) ?: break
                // Capped, so a small clock drift between UI and player corrects itself.
                delay((next.startMs - now).coerceIn(10L, 1_000L))
            }
        }
    }
    return index
}

@Composable
private fun PlainLyrics(lyrics: Lyrics.Plain) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
        items(lyrics.lines) { line ->
            Text(
                line,
                Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 4.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun NoLyrics(canAddFolder: Boolean, onFolderPicked: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(OpenDocumentTree()) { uri -> if (uri != null) onFolderPicked(uri) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.lyrics_none), style = MaterialTheme.typography.titleMedium)
        if (canAddFolder) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.lyrics_folder_body),
                Modifier.widthIn(max = 320.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = { picker.launch(null) }) {
                Icon(painterResource(R.drawable.ic_folder_open_20), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.lyrics_folder_action))
            }
        }
    }
}

/** Lyrics usually load within a few frames; a spinner that flashes would be worse than none. */
@Composable
private fun DelayedProgress() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        visible = true
    }
    if (visible) CircularProgressIndicator()
}
