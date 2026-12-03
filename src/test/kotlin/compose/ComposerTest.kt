package io.github.clacy44.creative.compose

import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.loadBrandKit
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private val brand = loadBrandKit(Path.of("brand/brand.json"))
private const val MESSAGE = "Refresh your everyday"

// 400 by 300: smaller than every canvas, and 4:3, a shape none of the ratios has.
private fun solid(color: Color): BufferedImage {
    val image = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(0, 0, image.width, image.height)
    g.dispose()
    return image
}

private fun creative(ratio: AspectRatio, hero: Color = Color.WHITE, message: String = MESSAGE) =
    compose(solid(hero), ratio, message, brand)

class ComposerTest {
    @Test
    fun `the image is exactly the ratio's size`() {
        AspectRatio.entries.forEach { ratio ->
            val image = creative(ratio).image
            assertEquals(ratio.width, image.width)
            assertEquals(ratio.height, image.height)
        }
    }

    @Test
    fun `textBox and logoBox lie inside the canvas`() {
        AspectRatio.entries.forEach { ratio ->
            val result = creative(ratio)
            val canvas = Rectangle(0, 0, ratio.width, ratio.height)
            assertTrue(canvas.contains(result.textBox), "text on $ratio")
            assertTrue(canvas.contains(result.logoBox), "logo on $ratio")
        }
    }

    @Test
    fun `on PORTRAIT the logo starts below the top 14 percent`() {
        assertTrue(creative(AspectRatio.PORTRAIT).logoBox.y >= AspectRatio.PORTRAIT.height * 0.14)
    }

    @Test
    fun `on PORTRAIT the text ends above the bottom 20 percent`() {
        val textBox = creative(AspectRatio.PORTRAIT).textBox
        assertTrue(textBox.y + textBox.height <= AspectRatio.PORTRAIT.height * 0.8)
    }

    @Test
    fun `a hero smaller than the canvas and of a different shape still covers it`() {
        val image = creative(AspectRatio.LANDSCAPE, Color.RED).image
        assertEquals(Color.RED.rgb, image.getRGB(image.width - 1, 0))
    }

    @Test
    fun `the hero is centred so both sides are cropped equally`() {
        val hero = solid(Color.RED)
        val g = hero.createGraphics()
        g.color = Color.BLUE
        g.fillRect(200, 0, 200, 300)
        g.dispose()
        val image = compose(hero, AspectRatio.SQUARE, MESSAGE, brand).image
        assertEquals(Color.RED.rgb, image.getRGB(520, 0))
        assertEquals(Color.BLUE.rgb, image.getRGB(560, 0))
    }

    @Test
    fun `the message is drawn`() {
        val result = creative(AspectRatio.SQUARE, Color.BLUE)
        val box = result.textBox
        val drawn = (box.x until box.x + box.width).any { x ->
            (box.y until box.y + box.height).any { y -> result.image.getRGB(x, y) == brand.textColor.rgb }
        }
        assertTrue(drawn)
    }

    @Test
    fun `the logo is drawn`() {
        val result = creative(AspectRatio.SQUARE, Color.RED)
        val box = result.logoBox
        assertNotEquals(Color.RED.rgb, result.image.getRGB(box.centerX.toInt(), box.centerY.toInt()))
    }

    @Test
    fun `the scrim darkens the picture behind the text`() {
        val image = creative(AspectRatio.SQUARE, Color.WHITE).image
        assertTrue(Color(image.getRGB(0, image.height - 1)).red < 128)
    }

    @Test
    fun `a longer message produces a taller textBox than a short one`() {
        val long = "Refresh your everyday with sparkling flavours made for long summer days outside"
        val longBox = creative(AspectRatio.SQUARE, message = long).textBox
        val shortBox = creative(AspectRatio.SQUARE, message = "Hi").textBox
        assertTrue(longBox.height > shortBox.height)
    }

    @Test
    fun `an impossible message throws`() {
        assertFailsWith<MessageTooLongException> { creative(AspectRatio.SQUARE, message = "word ".repeat(300)) }
    }
}
