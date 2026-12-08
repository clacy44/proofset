package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val BACKDROP = "#E6E6E6"
private val backdropRgb = Color.decode(BACKDROP).rgb
private val shadow = Shadow("#000000", 0.0, 6.0, 12.0, 0.6)

/** An opaque 60 by 60 block in the middle of a transparent 100 by 100 picture: a cut-out with a transparent rim. */
private fun blockWithRim(): BufferedImage = BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB).also { image ->
    image.createGraphics().apply {
        color = Color(0x2A, 0x4B, 0x8D)
        fillRect(20, 20, 60, 60)
        dispose()
    }
}

private val pictures = ImageSource { ref -> if (ref == "block") blockWithRim() else null }

private fun context() = migasolContext(pictures)

private fun BufferedImage.luma(x: Int, y: Int) = rgbAt(x, y).let { it.red + it.green + it.blue }

/** The shadow of a picture layer: cast by what is drawn, under the picture, and part of the layer's sprite. */
class ImageShadowTest {
    // The layer's box is (50, 50, 200, 200); the picture is contained in it at twice its size, so the block covers x
    // and y 90..210.
    private fun layer(shadow: Shadow?) = imageLayer(
        "product",
        "block",
        50.0,
        50.0,
        200.0,
        200.0,
        fit = ImageFit.CONTAIN,
        shadow = shadow
    )

    private fun render(shadow: Shadow?) = renderDocument(doc(300, 300, layer(shadow), background = BACKDROP), context()).image

    @Test
    fun `the pixels just below a contained block with a transparent rim are darker than the backdrop with a shadow and equal to it without`() {
        val with = render(shadow)
        val without = render(null)
        for (y in 212..216) {
            assertEquals(backdropRgb, without.getRGB(150, y), "without a shadow row $y is the backdrop")
            assertTrue(
                with.luma(150, y) < without.luma(150, y) - 60,
                "with a shadow row $y is darker: ${with.luma(150, y)} against ${without.luma(150, y)}"
            )
        }
        assertEquals(Color(0x2A, 0x4B, 0x8D).rgb, with.getRGB(150, 150), "the picture is drawn over its own shadow")
    }

    @Test
    fun `the shadow follows the transparency of the picture, not the layer's box`() {
        val with = render(shadow)
        // The box's lower left corner lies in the picture's transparent rim, further from the block than the shadow
        // reaches.
        assertEquals(backdropRgb, with.getRGB(52, 248))
        assertEquals(backdropRgb, with.getRGB(248, 248))
        assertEquals(backdropRgb, with.getRGB(52, 52))
        // Beside the block the shadow fades out instead of stopping at the block's edge.
        val beside = with.luma(86, 150)
        assertTrue(beside < with.luma(60, 150) && beside > 0, "a soft fall-off beside the block")
    }

    @Test
    fun `a masked cover picture casts the shadow of its mask`() {
        val layer = imageLayer(
            "hero",
            "redblue",
            50.0,
            50.0,
            200.0,
            200.0,
            mask = Mask(ShapeKind.ELLIPSE),
            shadow = shadow
        )
        val image = renderDocument(doc(300, 300, layer, background = BACKDROP), migasolContext(fixtureImages)).image
        assertTrue(
            image.luma(150, 253) < image.luma(150, 300 - 2) - 40,
            "darker just under the ellipse than far from it"
        )
        assertEquals(
            backdropRgb,
            image.getRGB(52, 248),
            "the corner of the box is outside the ellipse and out of the shadow's reach"
        )
    }

    @Test
    fun `the sprite of a layer with a shadow is larger than its box by the shadow's extent and the same layer without one is the box`() {
        val plain = assertNotNull(renderLayer(layer(null), context(), 1.0))
        assertEquals(Box(50.0, 50.0, 200.0, 200.0), plain.metrics.sprite)
        val shaded = assertNotNull(renderLayer(layer(shadow), context(), 1.0))
        // dx 0, dy 6, blur 12: the fade reaches 12 px each way beyond the box shifted down by 6.
        assertEquals(Box(38.0, 44.0, 224.0, 224.0), shaded.metrics.sprite)
        assertEquals(224 to 224, shaded.image.width to shaded.image.height)
        assertEquals(
            Box(50.0, 50.0, 200.0, 200.0),
            shaded.metrics.bounds,
            "the bounds stay the box: the shadow is not the layer"
        )
        assertTrue(
            shaded.image.alphaAt(112, 170) > 0,
            "the sprite holds the shadow under the block (document 150, 214)"
        )
        assertEquals(0, plain.image.alphaAt(100, 164), "a layer with no shadow is transparent there")
    }

    @Test
    fun `the sprite and the document agree on a layer with a shadow`() {
        val full = renderDocument(doc(300, 300, layer(shadow)), context()).image
        val sprite = assertNotNull(renderLayer(layer(shadow), context(), 1.0))
        val at = sprite.metrics.sprite
        var worst = 0
        for (y in 0 until sprite.image.height) for (x in 0 until sprite.image.width) {
            worst = maxOf(worst, abs(sprite.image.alphaAt(x, y) - full.alphaAt(x + at.x.toInt(), y + at.y.toInt())))
        }
        assertTrue(worst <= 2, "worst alpha difference $worst")
    }
}
