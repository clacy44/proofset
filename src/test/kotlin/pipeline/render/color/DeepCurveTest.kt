package io.github.clacy44.creative.pipeline.render.color

import io.github.clacy44.creative.pipeline.document.style.ToneMode
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The old deep curve, kept here to measure the new one against: gamma 2.0 and contrast 1.4 around 0.45, cut at 0 and 255. */
internal fun oldDeepLevel(gray: Int): Int {
    val dark = (gray / 255.0).pow(2.0)

    return (((dark - 0.45) * 1.4 + 0.45) * 255 + 0.5).toInt().coerceIn(0, 255)
}

/** The deep curve (DeepCurve.kt): darker and harder than the picture, and never black above black. */
class DeepCurveTest {
    private val levels = (0 until 256).map { deepLevels[it] }

    @Test
    fun `black stays black and white stays white, and no other gray is black`() {
        assertEquals(0, levels.first())
        assertEquals(255, levels.last())

        for (gray in 1 until 256)
            assertTrue(levels[gray] > 0, "gray $gray comes out black")
    }

    @Test
    fun `the curve is continuous and strictly increasing on every step of 0 to 255, and the levels never fall`() {
        assertEquals(0.0, deepCurve(0.0), 1e-12)
        assertEquals(1.0, deepCurve(1.0), 1e-9)

        for (gray in 0 until 255) {
            val low = deepCurve(gray / 255.0)
            val high = deepCurve((gray + 1) / 255.0)
            assertTrue(high > low, "gray $gray gives $low and gray ${gray + 1} gives $high")
            assertTrue(high - low < 0.05, "a jump between gray $gray and ${gray + 1}: ${high - low}")
        }

        for (gray in 0 until 255)
            assertTrue(levels[gray] <= levels[gray + 1], "level falls at $gray")
    }

    @Test
    fun `the shadows have a soft toe where the clip was`() {
        assertTrue(levels[48] >= 16, "gray 48 comes out at ${levels[48]}")
        assertTrue(levels[91] >= 40, "gray 91 comes out at ${levels[91]}")
    }

    @Test
    fun `from the midtones up the result is within 10 percent of the old curve, so a deep photograph still reads as deep`() {
        for (gray in 128 until 256) {
            val before = oldDeepLevel(gray)
            assertTrue(abs(levels[gray] - before) <= before * 0.10, "gray $gray was $before and is ${levels[gray]}")
        }
    }

    @Test
    fun `the curve still darkens, the shadows and midtones from 48 to 160 come out darker than they went in, and a mid gray far darker`() {
        for (gray in 48..160)
            assertTrue(levels[gray] < gray, "gray $gray is made lighter, to ${levels[gray]}")

        assertTrue(levels[128] < 60, "${levels[128]}")
    }

    @Test
    fun `the other tones are bit for bit what they were, mono keeps the gray, and tinted moves it by the share`() {
        val gray = BufferedImage(256, 1, BufferedImage.TYPE_INT_ARGB)

        for (x in 0 until 256)
            gray.setRGB(x, 0, (255 shl 24) or (x shl 16) or (x shl 8) or x)

        val mono = toned(gray, ResolvedTone(ToneMode.MONO, 0, 0))
        val tinted = toned(gray, ResolvedTone(ToneMode.TINTED, 0xFF0000, 70))

        for (x in 0 until 256) {
            assertEquals(x, mono.getRGB(x, 0) and 0xFF, "mono at $x")
            assertEquals((x * 30 + 255 * 70 + 50) / 100, tinted.getRGB(x, 0) shr 16 and 0xFF, "tinted red at $x")
            assertEquals((x * 30 + 50) / 100, tinted.getRGB(x, 0) and 0xFF, "tinted blue at $x")
        }
    }
}
