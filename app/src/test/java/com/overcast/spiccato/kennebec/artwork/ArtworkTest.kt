package com.overcast.spiccato.kennebec.artwork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.overcast.spiccato.kennebec.data.ArtworkKey
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtworkTest {

    @Test
    fun `text stays readable for any cover colour in both themes`() {
        val channels = listOf(0, 64, 128, 192, 255)
        val samples = channels.flatMap { r -> channels.flatMap { g -> channels.map { b -> Color.rgb(r, g, b) } } }
        for (surface in samples) for (accent in samples) for (dark in listOf(true, false)) {
            val c = ArtworkSeed(accent, surface).toColors(dark)
            for ((foreground, background) in listOf(
                c.onSurface to c.surface,
                c.onSurfaceVariant to c.surface,
                c.accent to c.surface,
                c.onAccent to c.accent,
            )) {
                assertTrue(
                    "accent=${accent.toUInt().toString(16)} surface=${surface.toUInt().toString(16)} dark=$dark",
                    ColorUtils.calculateContrast(foreground, background) >= MIN_CONTRAST,
                )
            }
        }
    }

    @Test
    fun `picks the vivid colour as accent and the largest as surface`() {
        val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(20, 40, 90))
            drawRect(0f, 0f, 60f, 60f, Paint().apply { color = Color.rgb(240, 120, 20) })
        }
        val seed = extractSeed(bitmap)!!
        assertTrue(Color.red(seed.accent) > Color.blue(seed.accent))
        assertTrue(Color.blue(seed.surface) > Color.red(seed.surface))
    }

    @Test
    fun `grey covers stay grey`() {
        val c = ArtworkSeed(Color.GRAY, Color.BLACK).toColors(dark = true)
        assertEquals(Color.red(c.accent), Color.blue(c.accent))
    }

    @Test
    fun `decodes each cover and palette once`() = runBlocking {
        var loads = 0
        val loader = ArtworkLoader({ _, _, _ ->
            loads++
            Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        })
        val palette = ArtworkPaletteRepository(loader)
        val key = ArtworkKey(1, 1)
        assertSame(palette.seed(key), palette.seed(key.copy()))
        assertEquals(1, loads)
        palette.seed(key.copy(version = 2))
        assertEquals("a retagged album is read again", 2, loads)
    }

    @Test
    fun `missing covers are remembered`() = runBlocking {
        var loads = 0
        val loader = ArtworkLoader({ _, _, _ -> loads++; throw IOException() })
        repeat(3) { assertNull(loader.load(ArtworkKey(1, 1), ArtworkSize.Thumbnail)) }
        assertNull(ArtworkPaletteRepository(loader).seed(ArtworkKey(1, 1)))
        assertEquals(1, loads)
    }

    @Test
    fun `downsamples large images`() {
        assertEquals(4, sampleSize(3000, 3000, 640))
        assertEquals(1, sampleSize(500, 3000, 640))
        assertNotEquals(0, sampleSize(-1, -1, 640))
    }
}
