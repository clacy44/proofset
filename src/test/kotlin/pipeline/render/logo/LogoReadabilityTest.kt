package io.github.clacy44.creative.pipeline.render.logo

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.LinearFill
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.migasolTokens
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val dark = Color(0x3B, 0x24, 0x17)
private val cream = Color(0xF4, 0xEB, 0xDD)
private val orange = Color(0xD9, 0x82, 0x2B)

/** A transparent picture with one rectangle of [color] in the middle: a wordmark with no background of its own. */
private fun wordmark(color: Color, width: Int = 200, height: Int = 50): BufferedImage {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(width / 10, height / 4, width * 8 / 10, height / 2)
    g.dispose()
    return image
}

/** A picture filled edge to edge with [ground] and a rectangle of [color] on it: a badge. */
private fun badge(ground: Color, color: Color): BufferedImage {
    val image = BufferedImage(200, 50, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = ground
    g.fillRect(0, 0, 200, 50)
    g.color = color
    g.fillRect(40, 15, 120, 20)
    g.dispose()
    return image
}

class LogoReadabilityTest {
    private val tokens = migasolTokens

    @Test
    fun `the ink of a wordmark with no background is its color, and it carries no ground of its own`() {
        val ink = assertNotNull(logoInkOf(wordmark(dark)))
        assertFalse(ink.carriesGround)
        assertEquals(1, ink.shares.size)
        assertEquals(dark, ink.shares.single().color)
        assertEquals(1.0, ink.shares.single().share, 1e-9)
    }

    @Test
    fun `a logo with a background of its own carries its ground, and the ink is the background first`() {
        val ink = assertNotNull(logoInkOf(badge(cream, dark)))
        assertTrue(ink.carriesGround)
        assertEquals(cream, ink.shares.first().color)
        assertEquals(1.0, ink.shares.sumOf { it.share }, 1e-9)
    }

    @Test
    fun `a picture with nothing opaque has no ink`() {
        assertNull(logoInkOf(BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB)))
    }

    @Test
    fun `a very large logo is read on a grid and gives the same colors`() {
        val ink = assertNotNull(logoInkOf(wordmark(orange, 4000, 4000)))
        assertEquals(orange, ink.shares.single().color)
    }

    @Test
    fun `a wordmark in the color of its ground is not seen, and on a light ground it is`() {
        val ink = assertNotNull(logoInkOf(wordmark(dark)))
        assertEquals(0.0, seenShare(ink, dark), 1e-9)
        assertEquals(1.0, seenShare(ink, cream), 1e-9)
        assertFalse(isReadable(ink, listOf(cream, dark)), "one bad ground is enough")
        assertEquals(0.0, worstSeenShare(ink, listOf(cream, dark)), 1e-9)
    }

    @Test
    fun `a logo that carries its ground is seen on any ground`() {
        val ink = assertNotNull(logoInkOf(badge(dark, cream)))
        assertEquals(1.0, seenShare(ink, dark), 1e-9)
        assertTrue(isReadable(ink, listOf(dark, cream)))
    }

    @Test
    fun `an accent that stands out does not make a wordmark readable when most of the logo vanishes`() {
        val image = wordmark(dark)
        val g = image.createGraphics()
        g.color = orange
        g.fillRect(0, 0, 20, 50)
        g.dispose()
        val ink = assertNotNull(logoInkOf(image))
        assertFalse(isReadable(ink, listOf(dark)))
    }

    @Test
    fun `the page and a panel are flat grounds, and a panel over half the box gives both colors`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#102030"))
        assertEquals(
            listOf(Color(0x10, 0x20, 0x30)),
            flatGroundsUnder(listOf(page), Box(20.0, 20.0, 100.0, 40.0), tokens)
        )
        val panel = shapeLayer("panel", ShapeKind.RECT, 0.0, 0.0, 70.0, 300.0, fill = solid("#FFFFFF"))
        val both = assertNotNull(flatGroundsUnder(listOf(page, panel), Box(20.0, 20.0, 100.0, 40.0), tokens))
        assertEquals(setOf(Color.WHITE, Color(0x10, 0x20, 0x30)), both.toSet())
    }

    @Test
    fun `a panel with a color of the brand is read through the brand's tokens`() {
        val panel = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("brand:primary"))
        assertEquals(
            listOf(tokens.colors.getValue("primary")),
            flatGroundsUnder(listOf(panel), Box(20.0, 20.0, 100.0, 40.0), tokens)
        )
    }

    @Test
    fun `a half see-through panel is mixed with what is under it`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#000000"))
        val veil = shapeLayer("veil", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#FFFFFF"), opacity = 0.5)
        assertEquals(
            listOf(Color(127, 127, 127)),
            flatGroundsUnder(listOf(page, veil), Box(20.0, 20.0, 100.0, 40.0), tokens)
        )
    }

    @Test
    fun `a gradient or a picture under the logo is no flat ground, and an opaque panel above them is`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#102030"))
        val gradient = shapeLayer(
            "fade", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0,
            fill = LinearFill(90.0, listOf(GradientStop(0.0, "#000000"), GradientStop(1.0, "#FFFFFF")))
        )
        val picture = imageLayer("hero", "scene", 0.0, 0.0, 400.0, 300.0)
        val box = Box(20.0, 20.0, 100.0, 40.0)
        assertNull(flatGroundsUnder(listOf(page, gradient), box, tokens))
        assertNull(flatGroundsUnder(listOf(page, picture), box, tokens))
        val panel = shapeLayer("panel", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#FFFFFF"))
        assertEquals(listOf(Color.WHITE), flatGroundsUnder(listOf(page, picture, panel), box, tokens))
    }

    @Test
    fun `a picture elsewhere on the page does not matter, and an outline alone leaves the ground as it was`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#102030"))
        val far = imageLayer("hero", "scene", 250.0, 0.0, 150.0, 300.0)
        val outline = shapeLayer("ring", ShapeKind.ELLIPSE, 0.0, 0.0, 400.0, 300.0, fill = null)
        assertEquals(
            listOf(Color(0x10, 0x20, 0x30)),
            flatGroundsUnder(listOf(page, far, outline), Box(20.0, 20.0, 100.0, 40.0), tokens)
        )
    }

    @Test
    fun `a polygon covers only the points inside it`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#102030"))
        // the left half of the page, cut on the slant from the top middle to the bottom left
        val slant = shapeLayer(
            "panel", ShapeKind.POLYGON, 0.0, 0.0, 400.0, 300.0, fill = solid("#FFFFFF"),
            points = listOf(Point(0.0, 0.0), Point(0.5, 0.0), Point(0.0, 1.0))
        )
        assertEquals(listOf(Color.WHITE), flatGroundsUnder(listOf(page, slant), Box(10.0, 10.0, 60.0, 20.0), tokens))
        assertEquals(
            listOf(Color(0x10, 0x20, 0x30)),
            flatGroundsUnder(listOf(page, slant), Box(300.0, 200.0, 60.0, 20.0), tokens)
        )
    }

    @Test
    fun `a hidden panel is not a ground`() {
        val page = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#102030"))
        val hidden = shapeLayer("panel", ShapeKind.RECT, 0.0, 0.0, 400.0, 300.0, fill = solid("#FFFFFF")).copy(
            visible = false
        )
        assertEquals(
            listOf(Color(0x10, 0x20, 0x30)),
            flatGroundsUnder(listOf(page, hidden), Box(20.0, 20.0, 100.0, 40.0), tokens)
        )
    }

    @Test
    fun `the kit's logo colors are read from its pictures`() {
        val ink = assertNotNull(tokens.logoInks[LogoVariant.PRIMARY])
        assertTrue(ink.carriesGround, "the MigaSol logo is a badge with its own cream ground")
    }
}
