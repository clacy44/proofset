package io.github.clacy44.creative.pipeline.render.color

import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.render.alphaAt
import io.github.clacy44.creative.pipeline.render.ctx
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.near
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.rgbAt
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * The tone of a picture (ImageTone.kt): what the pixels become, that the product's layer is not touched, and how the
 * tone is stored.
 */
class ImageToneTest {
    private val mono = ImageTone(ToneMode.MONO)

    /** Hundreds of distinct colors with alpha, so that a channel mix that is wrong for any of them shows. */
    private fun colored(): BufferedImage = BufferedImage(40, 30, BufferedImage.TYPE_INT_ARGB).also { image ->
        for (y in 0 until image.height)
            for (x in 0 until image.width)
                image.setRGB(x, y, ((x * 6) % 256 shl 24) or ((x * 37 + y) % 256 shl 16) or ((y * 53 + x * 11) % 256 shl 8) or (x * 7 + y * 29) % 256)
    }

    private fun resolved(tone: ImageTone) = resolveTone(tone, ctx().tokens)

    @Test
    fun `a mono picture has equal red, green and blue in every pixel and keeps its alpha`() {
        val source = colored()
        val made = toned(source, resolved(mono))
        assertEquals(source.width to source.height, made.width to made.height)

        for (y in 0 until source.height)
            for (x in 0 until source.width) {
                val c = made.rgbAt(x, y)
                assertTrue(c.red == c.green && c.green == c.blue, "($x, $y) is $c")
                assertEquals(source.alphaAt(x, y), made.alphaAt(x, y), "alpha at ($x, $y)")
            }
    }

    @Test
    fun `a mono pixel is its luminance, so black stays black, white stays white and a gray stays the same gray`() {
        val source = BufferedImage(3, 1, BufferedImage.TYPE_INT_RGB)
        source.setRGB(0, 0, 0x000000)
        source.setRGB(1, 0, 0xFFFFFF)
        source.setRGB(2, 0, 0x808080)
        val made = toned(source, resolved(mono))
        assertEquals(listOf(0, 255, 128), (0 until 3).map { made.rgbAt(it, 0).red })
        val red = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, 0xFF0000) }
        assertEquals(76, toned(red, resolved(mono)).rgbAt(0, 0).red, "pure red is 0.299 of white")
    }

    @Test
    fun `a deep picture is gray like a mono one but darker and harder, keeps black, white and its alpha, and never makes a gray lighter than a lighter one`() {
        assertEquals(ResolvedTone(ToneMode.DEEP, 0, 0), resolved(ImageTone(ToneMode.DEEP)))
        val ramp = BufferedImage(256, 1, BufferedImage.TYPE_INT_ARGB).also { image -> for (x in 0 until 256) image.setRGB(x, 0, (200 shl 24) or (x shl 16) or (x shl 8) or x) }
        val deep = toned(ramp, resolved(ImageTone(ToneMode.DEEP)))
        val levels = (0 until 256).map { deep.rgbAt(it, 0) }
        assertTrue(levels.all { it.red == it.green && it.green == it.blue }, "every pixel is a gray")
        assertTrue(levels.all { it.alpha == 200 }, "alpha is kept")
        assertEquals(0, levels.first().red, "black stays black")
        assertEquals(255, levels.last().red, "white stays white")
        assertTrue(
            levels.zipWithNext().all { (a, b) -> a.red <= b.red },
            "a lighter gray is never made darker than a darker one"
        )
        assertTrue(levels[128].red < 80, "a mid gray is made much darker: ${levels[128].red}")
        assertTrue(levels[64].red in 1..40, "a dark gray is dark but not black: ${levels[64].red}")
        assertTrue(levels[230].red > 200, "a light gray stays light: ${levels[230].red}")
        assertTrue((0 until 256).count { levels[it].red != it } > 200, "the picture is changed almost everywhere")
        // The contrast is stretched: the gray 200 and the gray 100 are further apart than they were.
        assertTrue(levels[200].red - levels[100].red > 100, "${levels[200].red} and ${levels[100].red}")
        // Mono and tinted are as they were.
        assertEquals(128, toned(ramp, resolved(mono)).rgbAt(128, 0).red)
    }

    @Test
    fun `a tinted picture is its grays moved toward the tint by the amount, and the default amount is 70 in 100`() {
        assertEquals(70, ImageTone().amount)
        val gray = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).also { it.setRGB(0, 0, 0xC8808080.toInt()) }
        val tinted = toned(gray, resolved(ImageTone(ToneMode.TINTED, "#FF0000")))
        // 128 * 30 / 100 + 255 * 70 / 100 = 38.4 + 178.5 and 128 * 30 / 100 + 0 = 38.4
        assertEquals(Color(217, 38, 38, 200), tinted.rgbAt(0, 0))
        assertEquals(
            Color(128, 128, 128, 200),
            toned(gray, resolved(ImageTone(ToneMode.TINTED, "#FF0000", amount = 0))).rgbAt(0, 0)
        )
        assertEquals(
            Color(255, 0, 0, 200),
            toned(gray, resolved(ImageTone(ToneMode.TINTED, "#FF0000", amount = 100))).rgbAt(0, 0)
        )
    }

    @Test
    fun `a tint may name a brand color, and a tinted tone with no tint reads as mono`() {
        val tokens = ctx().tokens
        val surface = resolveColor("brand:surface", tokens).rgb and 0xFFFFFF
        assertEquals(
            ResolvedTone(ToneMode.TINTED, surface, 70),
            resolveTone(ImageTone(ToneMode.TINTED, "brand:surface"), tokens)
        )
        assertEquals(ResolvedTone(ToneMode.MONO, 0, 0), resolveTone(ImageTone(ToneMode.TINTED), tokens))
        assertEquals(null, resolveTone(ImageTone(), tokens))
    }

    @Test
    fun `no tone gives the picture itself, and a toned copy is made once for a picture and a tone`() {
        val source = colored()
        assertSame(source, toned(source, null))
        val once = toned(source, resolved(mono))
        assertSame(once, toned(source, resolved(mono)), "the same picture and tone")
        assertNotSame(
            once,
            toned(source, resolved(ImageTone(ToneMode.TINTED, "#FF0000"))),
            "another tone is another copy"
        )
        assertNotSame(once, toned(colored(), resolved(mono)), "another picture is another copy")
    }

    @Test
    fun `a mono picture is drawn in grays through its mask and window, and the same layer without a tone is drawn in color`() {
        val plain = renderDocument(doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0)), ctx())
        val gray = renderDocument(
            doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0, tone = mono)),
            ctx()
        )
        assertTrue(near(plain.image.rgbAt(30, 150), Color.RED), "the left half is red without a tone")

        for (x in listOf(30, 150, 270))
            for (y in listOf(20, 150, 280)) {
                val c = gray.image.rgbAt(x, y)
                assertTrue(c.red == c.green && c.green == c.blue, "($x, $y) is $c")
            }

        assertTrue(
            gray.image.rgbAt(30, 150).red > gray.image.rgbAt(270, 150).red,
            "red is brighter than blue in the grays"
        )
    }

    @Test
    fun `a layer that keeps its colors is drawn in color beside a toned one`() {
        val both = renderDocument(
            doc(
                600, 300,
                imageLayer("backdrop", "redblue", 0.0, 0.0, 300.0, 300.0, tone = mono),
                imageLayer("product", "redblue", 300.0, 0.0, 300.0, 300.0)
            ),
            ctx()
        )
        val left = both.image.rgbAt(30, 150)
        assertTrue(left.red == left.green && left.green == left.blue, "the toned layer is gray: $left")
        assertTrue(near(both.image.rgbAt(330, 150), Color.RED), "the layer without a tone is red")
    }

    @Test
    fun `a document with a tone reads back to the same document, writes the tone, and writes nothing for a layer without one`() {
        val tinted = ImageTone(ToneMode.TINTED, "brand:surface", 55)
        val document = doc(
            300,
            300,
            imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0, tone = tinted),
            imageLayer("plain", "redblue", 0.0, 0.0, 10.0, 10.0)
        )
        val text = encodeDocument(document)
        assertEquals(document, decodeDocument(text))
        assertEquals(emptyList(), validateDocument(document))
        val layers = documentJson.parseToJsonElement(text).jsonObject.getValue("layers").jsonArray
        assertTrue("tone" in layers[0].jsonObject, "the toned layer has its tone")
        assertFalse("tone" in layers[1].jsonObject, "the default is not written")
        assertFalse("tone" in encodeDocument(doc(300, 300, imageLayer("plain", "redblue", 0.0, 0.0, 10.0, 10.0))))
    }

    @Test
    fun `a tone outside 0 to 100, a tinted tone with no tint and a tint that is not a color are refused`() {
        fun problems(tone: ImageTone) = validateDocument(
            doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0, tone = tone))
        )
        assertEquals(1, problems(ImageTone(ToneMode.TINTED, "#FF0000", 101)).size)
        assertEquals(1, problems(ImageTone(ToneMode.TINTED, "#FF0000", -1)).size)
        assertEquals(1, problems(ImageTone(ToneMode.TINTED)).size)
        assertEquals(1, problems(ImageTone(ToneMode.TINTED, "red")).size)
        assertEquals(emptyList(), problems(ImageTone(ToneMode.MONO)))
    }
}
