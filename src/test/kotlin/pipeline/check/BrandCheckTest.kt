package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.template.exampleBrands
import java.awt.Color
import java.awt.Rectangle
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val formatIds = listOf("social-square", "story", "leaderboard", "mobile-banner")

/** A built, rendered creative and the rectangle its logo was drawn in, the two things the pixel checks take. */
private class Shot(
    val image: BufferedImage,
    val logoBox: Rectangle2D,
    val kit: BrandKit
)

private fun shot(brandIndex: Int = 0, formatId: String = "social-square"): Shot {
    val brand = exampleBrands[brandIndex]
    val built = builtCreative(brand, formatId)
    val rendered = renderPair(built.document, built.renderContext).first
    val b = rendered.metrics.getValue("logo").bounds
    return Shot(rendered.image, Rectangle2D.Double(b.x, b.y, b.width, b.height), brand.kit)
}

private fun result(name: String, shot: Shot, kit: BrandKit = shot.kit) =
    brandChecks(shot.image, shot.logoBox, kit).single { it.name == name }

class BrandCheckTest {
    @Test
    fun `a normal creative passes both checks on four formats of both brands`() {
        exampleBrands.indices.forEach { brand ->
            formatIds.forEach { format ->
                val s = shot(brand, format)
                val results = brandChecks(s.image, s.logoBox, s.kit)
                assertTrue(results.all { it.passed }, "${exampleBrands[brand].id} $format: $results")
            }
        }
    }

    @Test
    fun `the results come in the order logo, accent color`() {
        val s = shot()
        assertEquals(listOf("logo_present", "brand_color_used"), brandChecks(s.image, s.logoBox, s.kit).map { it.name })
    }

    @Test
    fun `logo_present fails when the logo region is painted over`() {
        val s = shot()
        val g = s.image.createGraphics()
        g.color = Color.MAGENTA
        g.fill(s.logoBox)
        g.dispose()
        assertFalse(result("logo_present", s).passed)
    }

    @Test
    fun `logo_present accepts a whole-pixel rectangle that holds the drawn logo`() {
        val s = shot()
        val box = s.logoBox.bounds
        assertTrue(brandChecks(s.image, Rectangle(box.x, box.y, box.width, box.height), s.kit).first().passed)
    }

    @Test
    fun `logo_present fails when the creative has no logo box`() {
        val s = shot()
        val check = brandChecks(s.image, null, s.kit).first()
        assertFalse(check.passed)
        assertTrue("no logo" in check.detail)
    }

    @Test
    fun `brand_color_used fails when the accent color is nowhere in the image`() {
        val s = shot()
        val green = BrandKit(s.kit.brand, s.kit.logo, s.kit.font, s.kit.textColor, Color(10, 200, 10))
        assertFalse(result("brand_color_used", s, green).passed)
    }

    @Test
    fun `brand_color_used gives the same share as counting the pixels one at a time`() {
        val s = shot()
        var matching = 0L

        for (y in 0 until s.image.height)
            for (x in 0 until s.image.width) {
                val c = Color(s.image.getRGB(x, y))
                val a = s.kit.accentColor

                if (abs(c.red - a.red) <= 24 && abs(c.green - a.green) <= 24 && abs(c.blue - a.blue) <= 24)
                    matching++
            }

        val expected = matching * 100.0 / (s.image.width.toLong() * s.image.height)
        assertEquals(expected, result("brand_color_used", s).measured!!.toDouble(), 0.006)
    }

    @Test
    fun `a passing result says what is true without numbers, and still carries the measured number and the limit`() {
        val s = shot()
        val results = brandChecks(s.image, s.logoBox, s.kit)
        assertEquals(
            listOf("the logo matches the brand kit", "the brand's accent color is used"),
            results.map { it.detail }
        )
        results.forEach { assertTrue(it.passed && it.measured != null && it.limit != null, it.toString()) }
    }

    @Test
    fun `a failing result states the measured number and the limit in its detail and in its fields`() {
        val s = shot()
        val g = s.image.createGraphics()
        g.color = Color.MAGENTA
        g.fill(s.logoBox)
        g.dispose()
        val green = BrandKit(s.kit.brand, s.kit.logo, s.kit.font, s.kit.textColor, Color(10, 200, 10))
        brandChecks(s.image, s.logoBox, green).forEach {
            assertFalse(it.passed, it.toString())
            assertEquals(2, Regex("""\d+\.\d+""").findAll(it.detail).count(), it.detail)
            assertTrue(it.detail.contains(it.measured!!) && it.detail.contains(it.limit!!), it.toString())
        }
        assertTrue(result("logo_present", s).detail.startsWith("logo differs by "))
        assertTrue(result("brand_color_used", s, green).detail.startsWith("accent color covers "))
    }
}
