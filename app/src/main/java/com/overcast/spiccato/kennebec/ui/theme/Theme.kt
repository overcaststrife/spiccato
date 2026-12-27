package com.overcast.spiccato.kennebec.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.overcast.spiccato.kennebec.artwork.ArtworkSeed
import com.overcast.spiccato.kennebec.artwork.toColors

private val Light = scheme(
    base = lightColorScheme(),
    surface = Color(0xFFFAFAF7),
    onSurface = Color(0xFF1A1C1B),
    onSurfaceVariant = Color(0xFF565C59),
    accent = Color(0xFF2A6353),
    onAccent = Color.White,
)

private val Dark = scheme(
    base = darkColorScheme(),
    surface = Color(0xFF121413),
    onSurface = Color(0xFFE6E8E5),
    onSurfaceVariant = Color(0xFFA9AFAB),
    accent = Color(0xFF93CDB9),
    onAccent = Color(0xFF08201A),
)

@Composable
fun SpiccatoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/**
 * Re-tints everything inside from the current cover, or uses the app colours when [seed] is null.
 * A track change is one crossfade; the platform's "remove animations" setting makes it instant.
 */
@Composable
fun ArtworkTheme(seed: ArtworkSeed?, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = MaterialTheme.colorScheme
    val colors = remember(seed, dark) { seed?.toColors(dark) }

    val surface by crossfade(colors?.let { Color(it.surface) } ?: base.surface)
    val onSurface by crossfade(colors?.let { Color(it.onSurface) } ?: base.onSurface)
    val onSurfaceVariant by crossfade(colors?.let { Color(it.onSurfaceVariant) } ?: base.onSurfaceVariant)
    val accent by crossfade(colors?.let { Color(it.accent) } ?: base.primary)
    val onAccent by crossfade(colors?.let { Color(it.onAccent) } ?: base.onPrimary)

    MaterialTheme(
        colorScheme = scheme(base, surface, onSurface, onSurfaceVariant, accent, onAccent),
        content = content,
    )
}

@Composable
private fun crossfade(target: Color) = animateColorAsState(target, tween(400), label = "artwork color")

/** Builds every role the app uses from five colours, so nothing falls back to Material's default purple. */
private fun scheme(
    base: ColorScheme,
    surface: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    accent: Color,
    onAccent: Color,
): ColorScheme {
    val low = lerp(surface, onSurface, 0.04f)
    val container = lerp(surface, onSurface, 0.07f)
    val high = lerp(surface, onSurface, 0.11f)
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = high,
        onSecondaryContainer = onSurface,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = high,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = accent,
        surfaceContainerLowest = surface,
        surfaceContainerLow = low,
        surfaceContainer = container,
        surfaceContainerHigh = high,
        surfaceContainerHighest = high,
        outline = onSurfaceVariant,
        outlineVariant = high,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        inversePrimary = accent,
    )
}
