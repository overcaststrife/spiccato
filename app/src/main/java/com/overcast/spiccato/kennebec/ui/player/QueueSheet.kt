package com.overcast.spiccato.kennebec.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.playback.NowPlaying
import com.overcast.spiccato.kennebec.playback.PlayerConnection
import com.overcast.spiccato.kennebec.playback.PlayerState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(player: PlayerState, connection: PlayerConnection, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val order = remember(player.queueVersion) { connection.queueOrder() }
        QueueContent(
            order = order,
            currentIndex = player.queueIndex,
            item = connection::queueItem,
            onPlay = connection::playQueueItem,
            onRemove = connection::removeQueueItem,
        )
    }
}

/** Reads items by index as rows appear, so opening a long queue doesn't copy it. */
@Composable
internal fun QueueContent(
    order: IntArray,
    currentIndex: Int,
    item: (Int) -> NowPlaying?,
    onPlay: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = order.indexOf(currentIndex).coerceAtLeast(0))
    Text(
        stringResource(R.string.queue),
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    LazyColumn(state = listState) {
        items(order.size) { row ->
            val index = order[row]
            val track = remember(order, row) { item(index) } ?: return@items
            QueueRow(track, index == currentIndex, onPlay = { onPlay(index) }, onRemove = { onRemove(index) })
        }
    }
}

@Composable
private fun QueueRow(track: NowPlaying, isCurrent: Boolean, onPlay: () -> Unit, onRemove: () -> Unit) {
    val title = track.title.ifBlank { stringResource(R.string.untitled) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                title,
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
                Modifier.padding(14.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        } else {
            IconButton(onRemove) {
                Icon(
                    painterResource(R.drawable.ic_close_20),
                    stringResource(R.string.remove_from_queue, title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
