package com.overcast.spiccato.kennebec.artwork

import android.graphics.Bitmap
import android.util.LruCache
import androidx.annotation.ColorInt
import androidx.compose.runtime.Immutable
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.overcast.spiccato.kennebec.data.ArtworkKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The two colours taken from a cover. Independent of light or dark theme, so it can be cached. */
@Immutable
data class ArtworkSeed(@param:ColorInt val accent: Int, @param:ColorInt val surface: Int)

/** Readable colours derived from a seed for one theme mode. */
@Immutable
data class ArtworkColors(
    @param:ColorInt val surface: Int,
    @param:ColorInt val onSurface: Int,
    @param:ColorInt val onSurfaceVariant: Int,
    @param:ColorInt val accent: Int,
    @param:ColorInt val onAccent: Int,
)

class ArtworkPaletteRepository(
    private val loader: ArtworkLoader,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val seeds = LruCache<ArtworkKey, ArtworkSeed>(128)

    suspend fun seed(key: ArtworkKey): ArtworkSeed? {
        seeds[key]?.let { return it }
        val bitmap = loader.load(key, ArtworkSize.Thumbnail) ?: return null
        return withContext(dispatcher) { extractSeed(bitmap) }?.also { seeds.put(key, it) }
    }
}

internal fun extractSeed(bitmap: Bitmap): ArtworkSeed? {
    // Palette reads pixels directly, which hardware bitmaps don't allow.
    val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        bitmap
    }
    val palette = Palette.from(readable).maximumColorCount(12).resizeBitmapArea(112 * 112).generate()
    val dominant = palette.dominantSwatch ?: return null
    val accent = palette.vibrantSwatch
        ?: palette.lightVibrantSwatch
        ?: palette.darkVibrantSwatch
        ?: palette.mutedSwatch
        ?: dominant
    return ArtworkSeed(accent = accent.rgb, surface = dominant.rgb)
}

/** WCAG AA for body text. Every foreground/background pair in [ArtworkColors] meets it. */
internal const val MIN_CONTRAST = 4.5

fun ArtworkSeed.toColors(dark: Boolean): ArtworkColors {
    val hsl = FloatArray(3)

    ColorUtils.colorToHSL(surface, hsl)
    val hue = hsl[0]
    val tint = hsl[1].coerceAtMost(0.28f)
    val surfaceColor = hsl(hue, tint, if (dark) 0.10f else 0.94f)
    val onSurface = readable(hue, tint.coerceAtMost(0.12f), if (dark) 0.94f else 0.10f, surfaceColor, dark)
    val onSurfaceVariant = readable(hue, tint.coerceAtMost(0.12f), if (dark) 0.72f else 0.34f, surfaceColor, dark)

    ColorUtils.colorToHSL(accent, hsl)
    // Neutral covers stay neutral: saturation is capped, never raised.
    val accentColor = readable(
        hsl[0],
        hsl[1].coerceAtMost(0.75f),
        if (dark) hsl[2].coerceIn(0.55f, 0.80f) else hsl[2].coerceIn(0.25f, 0.45f),
        surfaceColor,
        dark,
    )
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    val onAccent = if (
        ColorUtils.calculateContrast(black, accentColor) >= ColorUtils.calculateContrast(white, accentColor)
    ) black else white
    return ArtworkColors(surfaceColor, onSurface, onSurfaceVariant, accentColor, onAccent)
}

/** Moves lightness away from the background until the contrast target is met. */
private fun readable(hue: Float, saturation: Float, start: Float, background: Int, dark: Boolean): Int {
    var lightness = start
    val step = if (dark) 0.03f else -0.03f
    var color = hsl(hue, saturation, lightness)
    while (ColorUtils.calculateContrast(color, background) < MIN_CONTRAST && lightness > 0f && lightness < 1f) {
        lightness = (lightness + step).coerceIn(0f, 1f)
        color = hsl(hue, saturation, lightness)
    }
    return color
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Int =
    ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness))
