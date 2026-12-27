package com.overcast.spiccato.kennebec.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.playback.PlayerState
import com.overcast.spiccato.kennebec.ui.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val TICK_MS = 250L
private const val STALL_DELAY_MS = 400L

/** Keeps the position current while visible, polling only when playback is actually advancing. */
@Composable
fun SeekBar(player: PlayerState, position: () -> Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var positionMs by remember { mutableLongStateOf(position()) }
    // Bound to the track, so a drag that outlives its song can't seek the next one.
    var scrubMs by remember(player.track?.trackId) { mutableStateOf<Long?>(null) }
    var stallVisible by remember { mutableStateOf(false) }

    LaunchedEffect(player.isPlaying, player.positionEpoch, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            positionMs = position()
            while (isActive && player.isPlaying) {
                delay(TICK_MS)
                positionMs = position()
            }
        }
    }
    LaunchedEffect(player.isStalled) {
        stallVisible = false
        if (player.isStalled) {
            delay(STALL_DELAY_MS)
            stallVisible = true
        }
    }

    SeekBarContent(
        phase = seekBarPhase(player, scrubbing = scrubMs != null, stallVisible = stallVisible),
        positionMs = (scrubMs ?: positionMs).coerceIn(0L, player.durationMs),
        durationMs = player.durationMs,
        onScrub = { scrubMs = it },
        onScrubEnd = {
            scrubMs?.let { target ->
                onSeek(target)
                // Hold the thumb at the target rather than jumping back until the next tick.
                positionMs = target
            }
            scrubMs = null
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekBarContent(
    phase: SeekBarPhase,
    positionMs: Long,
    durationMs: Long,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.seek_position)
    val value = stringResource(R.string.seek_value, formatDuration(positionMs), formatDuration(durationMs))
    val enabled = phase != SeekBarPhase.Disabled
    val colors = MaterialTheme.colorScheme
    val active = when (phase) {
        SeekBarPhase.Disabled -> Color.Transparent
        SeekBarPhase.Buffering -> colors.onSurfaceVariant
        else -> colors.primary
    }
    val inactive = colors.surfaceContainerHighest
    val slider = remember { SliderState() }
    slider.value = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f

    Column(modifier) {
        Slider(
            state = slider,
            onValueChange = { onScrub((it * durationMs).toLong()) },
            onValueChangeFinished = onScrubEnd,
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = value
            },
            thumb = {
                val size by animateDpAsState(
                    if (phase == SeekBarPhase.Scrubbing) 20.dp else 14.dp,
                    tween(120),
                    label = "thumb",
                )
                Box(Modifier.size(20.dp), Alignment.Center) {
                    Canvas(Modifier.size(20.dp)) { drawCircle(active, radius = size.toPx() / 2) }
                }
            },
            track = { state ->
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val y = center.y
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val start = if (rtl) size.width else 0f
                    val end = if (rtl) 0f else size.width
                    drawLine(inactive, Offset(start, y), Offset(end, y), size.height, StrokeCap.Round)
                    if (state.value > 0f) {
                        val x = start + (end - start) * state.value
                        drawLine(active, Offset(start, y), Offset(x, y), size.height, StrokeCap.Round)
                    }
                }
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Tabular digits keep the label from shifting every second.
            val style = MaterialTheme.typography.bodySmall.merge(TextStyle(fontFeatureSettings = "tnum"))
            Text(
                formatDuration(positionMs),
                style = style,
                color = if (phase == SeekBarPhase.Scrubbing) colors.primary else colors.onSurfaceVariant,
            )
            if (phase == SeekBarPhase.Buffering) {
                Text(stringResource(R.string.buffering), style = style, color = colors.onSurfaceVariant)
            }
            Text(formatDuration(durationMs), style = style, color = colors.onSurfaceVariant)
        }
    }
}
