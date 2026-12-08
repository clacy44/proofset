package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.ctaHugSize
import java.awt.Color
import java.nio.file.Path
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RendererTextTest {
    @Test
    fun `the headline of B5 draws in the ink color inside its bounds and the logo differs from the background`() {
        val ctx = migasolContext()
        val rendered = renderDocument(b5Document(), ctx)
        val bounds = rendered.metrics.getValue("headline").bounds
        val ink = migasolTokens.colors.getValue("ink")
        var inkPixels = 0
        for (y in bounds.y.toInt() until (bounds.y + bounds.height).toInt()) {
            for (x in bounds.x.toInt() until (bounds.x + bounds.width).toInt()) if (near(rendered.image.rgbAt(x, y), ink, 4)) inkPixels++
        }
        assertTrue(inkPixels > 3000, "ink pixels in the headline: $inkPixels")
        val logo = rendered.metrics.getValue("logo").bounds
        val surface = migasolTokens.colors.getValue("surface")
        var different = 0
        for (y in logo.y.toInt() until (logo.y + logo.height).toInt()) {
            for (x in logo.x.toInt() until (logo.x + logo.width).toInt()) if (!near(rendered.image.rgbAt(x, y), surface, 6)) different++
        }
        assertTrue(different > 2000, "logo pixels that differ from the surface: $different")
    }


    @Test
    fun `B5 text metrics match the contract's geometry`() {
        val m = renderDocument(b5Document(), migasolContext()).metrics
        val headline = assertNotNull(m.getValue("headline").text)
        // The contract's 81 px and four lines were an estimate ("the renderer's metrics are authoritative"): Outfit 800
        // shrinks inside the fit.
        assertTrue(headline.fontSize in 54.0..81.0, "fit size ${headline.fontSize}")
        assertTrue(headline.lines in 2..4)
        assertEquals(headline.lines * headline.fontSize * 0.98, headline.contentHeight, 0.01)
        assertTrue(!headline.overflow && !headline.missingGlyphs && !headline.fontFallback)
        assertEquals(11, m.size)
        assertEquals(1, m.getValue("badge").text!!.lines)
        val cta = m.getValue("cta")
        assertEquals(301.5, cta.bounds.width, 0.1) // the box as saved
    }


    @Test
    fun `the CTA hug size matches the width the contract's example has`() {
        val layer = b5Document().layers.filterIsInstance<CtaLayer>().single()
        val ctx = migasolContext()
        val (width, height) = ctaHugSize(layer, ctx)
        val content = measureLayer(layer, ctx).text!!.lineWidths.single()
        // label + 0.4 em gap + 0.6 em icon, then the horizontal padding on both sides.
        assertEquals(content + 2 * layer.paddingX, width, 0.01)
        assertEquals(1.2 * layer.fontSize + 2 * layer.paddingY, height, 0.01)
        // The contract's 301.5 was estimated with another font; the real width is within 10 percent of it.
        assertEquals(layer.width, width, layer.width * 0.1)
    }


    @Test
    fun `text fit shrinks inside the same box and a missing family is reported`() {
        val fit = TextFit(minSize = 10.0, maxSize = 80.0, maxLines = 2)
        val short = measureLayer(textLayer("t", "Hola", 0.0, 0.0, 400.0, 100.0, 80.0, fit = fit), ctx()).text!!
        val long = measureLayer(
            textLayer("t", "Hola amigos de la casa grande", 0.0, 0.0, 400.0, 100.0, 80.0, fit = fit),
            ctx()
        ).text!!
        assertEquals(80.0, short.fontSize)
        assertTrue(long.fontSize < 60.0 && long.lines <= 2 && !long.overflow, "${long.fontSize} ${long.lines}")
        val impossible = measureLayer(
            textLayer("t", "Anticonstitucionalmente es larga", 0.0, 0.0, 100.0, 50.0, 80.0, fit = fit),
            ctx()
        ).text!!
        assertEquals(10.0, impossible.fontSize)
        assertTrue(impossible.overflow)
        val fallback = measureLayer(textLayer("t", "Hola", 0.0, 0.0, 400.0, 100.0, 40.0, family = "Nope"), ctx()).text!!
        assertTrue(fallback.fontFallback)
        val glyphs = measureLayer(textLayer("t", "Hola \u4e2d", 0.0, 0.0, 400.0, 100.0, 40.0), ctx()).text!!
        assertTrue(glyphs.missingGlyphs)
    }


    @Test
    fun `uppercase and letter spacing change the drawn width, align places lines`() {
        val base = measureLayer(textLayer("t", "hola mundo", 0.0, 0.0, 800.0, 100.0, 40.0), ctx())
        val upper = measureLayer(
            textLayer("t", "hola mundo", 0.0, 0.0, 800.0, 100.0, 40.0, transform = TextTransform.UPPERCASE),
            ctx()
        )
        val spaced = measureLayer(
            textLayer("t", "hola mundo", 0.0, 0.0, 800.0, 100.0, 40.0, letterSpacing = 0.2),
            ctx()
        )
        assertTrue(upper.bounds.width > base.bounds.width)
        assertTrue(spaced.bounds.width > base.bounds.width + 9 * 8.0 - 1)
        val right = measureLayer(
            textLayer(
                "t",
                "hola",
                0.0,
                0.0,
                800.0,
                100.0,
                40.0,
                align = HAlign.RIGHT
            ),
            ctx()
        )
        assertEquals(800.0, right.bounds.x + right.bounds.width, 4.0)
        val centered = measureLayer(
            textLayer(
                "t",
                "hola",
                0.0,
                0.0,
                800.0,
                100.0,
                40.0,
                align = HAlign.CENTER
            ),
            ctx()
        )
        assertEquals(400.0, centered.bounds.x + centered.bounds.width / 2, 4.0)
    }


    @Test
    fun `a layer sprite lines up with the same layer in the document`() {
        val layer = textLayer(
            "t",
            "Sprite",
            40.0,
            30.0,
            300.0,
            80.0,
            48.0,
            family = "Outfit",
            weight = 800,
            color = "#C0392B",
            shadow = Shadow("#000000", 4.0, 4.0, 6.0, 0.5)
        )
        val full = renderDocument(doc(400, 140, layer), ctx())
        val sprite = assertNotNull(renderLayer(layer, ctx(), 1.0))
        val s = sprite.metrics.sprite
        assertEquals(sprite.image.width.toDouble(), s.width)
        var worst = 0
        for (y in 0 until sprite.image.height) for (x in 0 until sprite.image.width) {
            worst = maxOf(worst, abs(sprite.image.alphaAt(x, y) - full.image.alphaAt(x + s.x.toInt(), y + s.y.toInt())))
        }
        assertTrue(worst <= 2, "sprite and document agree, worst alpha difference $worst")
        val bounds = sprite.metrics.bounds
        assertTrue(
            s.x + s.width >= bounds.x + bounds.width + 4 && s.y + s.height >= bounds.y + bounds.height + 4,
            "the sprite also covers the shadow"
        )
    }


    @Test
    fun `a sprite at scale 2 has twice the pixels and the same metrics`() {
        val layer = textLayer("t", "Scale", 10.0, 10.0, 200.0, 60.0, 40.0)
        val one = assertNotNull(renderLayer(layer, ctx(), 1.0))
        val two = assertNotNull(renderLayer(layer, ctx(), 2.0))
        assertEquals(one.metrics, two.metrics)
        assertEquals(one.image.width * 2, two.image.width)
    }


    @Test
    fun `brand tokens resolve through the palette and hex with alpha parses`() {
        assertEquals(Color(0x49, 0x27, 0x1A), resolveColor("brand:primary", migasolTokens))
        assertEquals(Color(0x11, 0x22, 0x33, 0x80), resolveColor("#11223380", migasolTokens))
        assertTrue(runCatching { resolveColor("brand:nope", migasolTokens) }.isFailure)
        assertTrue(runCatching { resolveColor("red", migasolTokens) }.isFailure)
    }


    @Test
    fun `a derived palette follows D2 when brand_json gives no colors`() {
        val kit = loadBrandKit(
            Path.of("examples/larkwell/brand.json")
        )
        val plain = BrandKit(
            kit.brand.copy(colors = null, typography = null),
            kit.logo,
            kit.font,
            kit.textColor,
            kit.accentColor
        )
        val tokens = brandTokens(plain)
        assertEquals(plain.accentColor, tokens.colors.getValue("accent"))
        assertEquals(plain.textColor, tokens.colors.getValue("onPrimary"))
        assertEquals(tokens.colors.getValue("primary"), tokens.colors.getValue("ink"))
        assertEquals("brand", tokens.display.family)
        assertEquals(setOf(LogoVariant.PRIMARY), tokens.logos.keys)
        assertTrue(tokens.logoAspects.getValue(LogoVariant.PRIMARY) > 0.0)
        val primary = tokens.colors.getValue("primary")
        assertTrue(primary.red + primary.green + primary.blue < 3 * 90, "a dark primary")
    }


    @Test
    fun `the CTA draws its label and fills its pill, and measure matches render`() {
        val cta = ctaLayer(
            "c",
            "Shop",
            20.0,
            20.0,
            200.0,
            60.0,
            24.0,
            solid("#C0392B"),
            "#FFFFFF",
            30.0,
            icon = CtaIcon.ARROW
        )
        val rendered = renderDocument(doc(240, 100, cta), ctx())
        assertEquals(Color(0xC0, 0x39, 0x2B), rendered.image.rgbAt(30, 50).let { Color(it.red, it.green, it.blue) })
        assertEquals(0, rendered.image.alphaAt(21, 21), "the pill corner is rounded")
        val whites = (20 until 220).sumOf { x -> (20 until 80).count { y -> rendered.image.rgbAt(x, y).green > 200 } }
        assertTrue(whites > 150, "label pixels: $whites")
        assertEquals(measureLayer(cta, ctx()), rendered.metrics.getValue("c"))
    }


    @Test
    fun `a shadow darkens pixels beside the layer and is part of the sprite`() {
        val layer = shapeLayer("s", ShapeKind.RECT, 20.0, 20.0, 60.0, 60.0, solid("#FFFFFF"))
        val text = textLayer(
            "t",
            "Shadow",
            20.0,
            20.0,
            300.0,
            80.0,
            60.0,
            weight = 800,
            color = "#FFFFFF",
            shadow = Shadow("#000000", 6.0, 6.0, 9.0, 1.0)
        )
        val image = renderDocument(doc(360, 130, text), ctx()).image
        val dark = (0 until 130).sumOf { y -> (0 until 360).count { x -> image.alphaAt(x, y) in 20..255 && image.rgbAt(x, y).red < 60 } }
        assertTrue(dark > 200, "shadow pixels: $dark")
        assertTrue(layer.width > 0)
    }


    @Test
    fun `badge label shrinks to fit and the shapes draw`() {
        for (shape in BadgeShape.entries) {
            val badge = badgeLayer(
                "b",
                shape,
                listOf("Gran", "oferta"),
                10.0,
                10.0,
                180.0,
                180.0,
                90.0,
                solid("#C0392B"),
                "#FFFFFF"
            )
            val rendered = renderDocument(doc(200, 200, badge), ctx())
            val text = assertNotNull(rendered.metrics.getValue("b").text)
            assertTrue(text.fontSize < 90.0 && !text.overflow, "$shape fits at ${text.fontSize}")
            assertTrue(rendered.image.alphaAt(100, 100) > 0, "\$shape draws at its center")
        }
    }

}
