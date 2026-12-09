package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RendererTest {
    @Test
    fun `the image has the exact size for every preset and a custom size`() {
        val sizes = buildList {
            builtInFormats().mapTo(this) { it.width to it.height }
            add(601 to 301)
        }
        assertEquals(18, sizes.size)

        for ((w, h) in sizes) {
            val rendered = renderDocument(
                doc(w, h, shapeLayer("bg", ShapeKind.RECT, 0.0, 0.0, w.toDouble(), h.toDouble(), solid("#112233"))),
                ctx()
            )
            assertEquals(w to h, rendered.image.width to rendered.image.height)
            assertEquals(BufferedImage.TYPE_INT_ARGB, rendered.image.type)
        }

        val half = renderDocument(doc(1080, 1080), ctx(), scale = 0.5)
        assertEquals(540 to 540, half.image.width to half.image.height)
    }


    @Test
    fun `a cover image with a 400 by 300 source covers its box and focus 0_5 crops both sides equally`() {
        val rendered = renderDocument(doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0)), ctx())
        val image = rendered.image
        assertTrue(
            (0 until 300).all { y -> (0 until 300).all { x -> image.alphaAt(x, y) == 255 } },
            "every pixel of the box is covered"
        )
        // 400x300 covers a square by scaling to 300 tall and cropping 50 px of source off each side: the red/blue seam
        // stays central.
        assertTrue(near(image.rgbAt(10, 150), Color.RED))
        assertTrue(near(image.rgbAt(290, 150), Color.BLUE))
        assertTrue(near(image.rgbAt(140, 150), Color.RED))
        assertTrue(near(image.rgbAt(160, 150), Color.BLUE))
    }


    @Test
    fun `crop focus moves the window and zoom enlarges it`() {
        val left = renderDocument(
            doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0, crop = Crop(focusX = 0.0))),
            ctx()
        ).image
        assertTrue(near(left.rgbAt(10, 10), Color.RED))
        assertTrue(
            near(left.rgbAt(190, 10), Color.RED),
            "the window is clamped to the left edge: 300 of the 400 source px, so the seam is at 200"
        )
        assertTrue(near(left.rgbAt(210, 10), Color.BLUE))
        val zoomed = renderDocument(doc(300, 300, imageLayer("hero", "redblue", 0.0, 0.0, 300.0, 300.0, crop = Crop(focusX = 0.75, zoom = 2.0))), ctx()).image
        assertTrue(near(zoomed.rgbAt(150, 150), Color.BLUE), "zoom 2 centered on the blue half shows only blue")
        assertTrue(near(zoomed.rgbAt(5, 150), Color.BLUE))
    }


    @Test
    fun `contain shows the whole image inside the box`() {
        val rendered = renderDocument(
            doc(300, 300, imageLayer("img", "redblue", 0.0, 0.0, 300.0, 300.0, fit = ImageFit.CONTAIN)),
            ctx()
        ).image
        assertEquals(0, rendered.alphaAt(150, 10), "4:3 in a square leaves bands above and below")
        assertEquals(255, rendered.alphaAt(150, 150))
    }


    @Test
    fun `a circle mask edge is antialiased`() {
        val sprite = assertNotNull(renderLayer(imageLayer("hero", "redblue", 0.0, 0.0, 200.0, 200.0, mask = Mask(ShapeKind.ELLIPSE)), ctx(), 1.0))
        val alphas = (0 until sprite.image.height).flatMap { y -> (0 until sprite.image.width).map { x -> sprite.image.alphaAt(x, y) } }
        assertTrue(alphas.any { it in 1..254 }, "edge pixels are partly transparent")
        assertEquals(0, sprite.image.alphaAt(1, 1), "the corner is outside the circle")
        assertEquals(255, sprite.image.alphaAt(100, 100))
    }


    @Test
    fun `the mask edge is antialiased on fractional boxes and when rotated`() {
        val layer = imageLayer(
            "hero",
            "redblue",
            10.3,
            10.7,
            180.4,
            180.4,
            mask = Mask(ShapeKind.ELLIPSE),
            rotation = 20.0
        )
        val image = renderDocument(doc(220, 220, layer), ctx()).image
        val partly = (0 until 220).sumOf { y -> (0 until 220).count { x -> image.alphaAt(x, y) in 1..254 } }
        assertTrue(partly > 100, "partly transparent edge pixels: $partly")
    }


    @Test
    fun `ARCH is a semicircle on top of a rectangle, as a shape and as a mask`() {
        val shape = renderDocument(
            doc(200, 300, shapeLayer("arch", ShapeKind.ARCH, 0.0, 0.0, 200.0, 300.0, solid("#FF0000"))),
            ctx()
        ).image
        assertEquals(0, shape.alphaAt(2, 2), "top-left corner is cut")
        assertEquals(0, shape.alphaAt(197, 2))
        assertEquals(255, shape.alphaAt(100, 2), "the crown of the arch")
        assertEquals(255, shape.alphaAt(2, 150), "straight sides below the semicircle")
        assertEquals(255, shape.alphaAt(2, 297), "square bottom corners")
        val masked = renderDocument(
            doc(200, 300, imageLayer("hero", "redblue", 0.0, 0.0, 200.0, 300.0, mask = Mask(ShapeKind.ARCH))),
            ctx()
        ).image
        assertEquals(0, masked.alphaAt(2, 2))
        assertEquals(255, masked.alphaAt(100, 5))
        assertEquals(255, masked.alphaAt(100, 297))
        // A box shorter than half its width becomes the top half-ellipse of the box.
        val low = renderDocument(
            doc(400, 100, shapeLayer("arch", ShapeKind.ARCH, 0.0, 0.0, 400.0, 100.0, solid("#FF0000"))),
            ctx()
        ).image
        assertEquals(0, low.alphaAt(3, 3))
        assertEquals(255, low.alphaAt(200, 3))
        assertEquals(255, low.alphaAt(3, 97))
    }


    @Test
    fun `a missing image draws a gray hatch`() {
        val image = renderDocument(doc(100, 100, imageLayer("hero", "does-not-exist", 0.0, 0.0, 100.0, 100.0)), ctx()).image
        val colors = (0 until 100).flatMap { y -> (0 until 100).map { x -> image.argb(x, y) } }.toSet()
        assertTrue(colors.size in 2..40, "a flat background and diagonal lines: ${colors.size} colors")
        assertTrue(colors.all { val c = Color(it, true); abs(c.red - c.green) < 3 && abs(c.green - c.blue) < 3 && c.alpha == 255 })
    }


    @Test
    fun `opacity rotation hide and groups apply`() {
        val red = shapeLayer("red", ShapeKind.RECT, 10.0, 10.0, 80.0, 80.0, solid("#FF0000"), opacity = 0.5)
        val half = renderDocument(doc(100, 100, red), ctx()).image.rgbAt(50, 50)
        assertTrue(abs(half.alpha - 127) <= 2, "alpha \${half.alpha}")
        val rotated = renderDocument(
            doc(100, 100, shapeLayer("r", ShapeKind.RECT, 20.0, 40.0, 60.0, 20.0, solid("#00FF00"), rotation = 90.0)),
            ctx()
        ).image
        assertEquals(255, rotated.alphaAt(50, 25), "a 60 x 20 box turned a quarter lands tall, centered on (50, 50)")
        assertEquals(0, rotated.alphaAt(25, 50))
        val hidden = renderDocument(doc(100, 100, red), ctx(), hide = setOf("red"))
        assertEquals(0, hidden.image.alphaAt(50, 50))
        assertNull(hidden.metrics["red"])
        val group = groupLayer("g", 10.0, 10.0, 80.0, 80.0, opacity = 0.5)
        val member = shapeLayer("m", ShapeKind.RECT, 10.0, 10.0, 80.0, 80.0, solid("#0000FF"), groupId = "g")
        val grouped = renderDocument(doc(100, 100, group, member), ctx())
        assertTrue(abs(grouped.image.alphaAt(50, 50) - 127) <= 2)
        assertTrue(grouped.metrics.containsKey("g"))
        val hiddenGroup = renderDocument(
            doc(100, 100, groupLayer("g", 10.0, 10.0, 80.0, 80.0, visible = false), member),
            ctx()
        )
        assertEquals(0, hiddenGroup.image.alphaAt(50, 50))
        assertNull(renderLayer(group, ctx(), 1.0))
    }


    @Test
    fun `gradients run at their angle and the artboard background fills first`() {
        val horizontal = Fill.Linear(0.0, listOf(GradientStop(0.0, "#000000"), GradientStop(1.0, "#FFFFFF")))
        val image = renderDocument(
            doc(200, 100, shapeLayer("g", ShapeKind.RECT, 0.0, 0.0, 200.0, 100.0, horizontal), background = "#FF00FF"),
            ctx()
        ).image
        assertTrue(image.rgbAt(2, 50).red < 10)
        assertTrue(image.rgbAt(197, 50).red > 245)
        assertTrue(abs(image.rgbAt(100, 50).red - 127) < 6)
        val vertical = Fill.Linear(90.0, listOf(GradientStop(0.0, "#000000"), GradientStop(1.0, "#FFFFFF")))
        val v = renderDocument(doc(100, 200, shapeLayer("g", ShapeKind.RECT, 0.0, 0.0, 100.0, 200.0, vertical)), ctx()).image
        assertTrue(v.rgbAt(50, 2).red < 10 && v.rgbAt(50, 197).red > 245)
        val bare = renderDocument(doc(10, 10, background = "#FF00FF"), ctx()).image
        assertEquals(Color(255, 0, 255, 255), bare.rgbAt(5, 5))
    }


    @Test
    fun `group layers and transparent artboards behave`() {
        assertEquals(0, renderDocument(doc(20, 20), ctx()).image.alphaAt(5, 5))
        val g: Layer.Group = groupLayer("g", 0.0, 0.0, 10.0, 10.0)
        assertNull(renderLayer(g, ctx(), 1.0))
        assertEquals(Box(0.0, 0.0, 10.0, 10.0), measureLayer(g, ctx()).bounds)
    }

    // The three invariants of the old ComposerTest that were about drawing, held on documents the layout engine built
    // (E.5).
    private fun built(
        brand: ExampleBrand,
        template: String,
        formatId: String,
        hero: BufferedImage? = null
    ) =
        (buildDocument(
            builtInTemplate(template)!!, builtInFormats().single { it.id == formatId },
            brand.content(brand.products[0], "en"), brand.tokens, exampleFonts
        ) as BuildResult.Built).document to RenderContext(
            brand.tokens,
            exampleFonts,
            { ref -> if (ref == "hero/${brand.products[0].id}" && hero != null) hero else brand.images.image(ref) },
            Locale.forLanguageTag("en")
        )

    @Test
    fun `on a built document the headline's color is drawn inside its bounds`() {
        val (document, context) = built(migasol, "arch", "social-square")
        val rendered = renderDocument(document, context, 1.0)
        val b = rendered.metrics.getValue("headline").bounds
        val ink = Color(0x49, 0x27, 0x1A)
        val drawn = (b.x.toInt() until (b.x + b.width).toInt()).any { x ->
            (b.y.toInt() until (b.y + b.height).toInt()).any { y -> near(rendered.image.rgbAt(x, y), ink, 2) }
        }
        assertTrue(drawn, "no pixel of the headline's own color inside $b")
    }

    @Test
    fun `on a built document the logo's pixels differ from what is behind it`() {
        val (document, context) = built(larkwell, "diagonal", "social-square")
        val with = renderDocument(document, context, 1.0)
        val without = renderDocument(document, context, 1.0, hide = setOf("logo"))
        val b = with.metrics.getValue("logo").bounds
        val differs = (b.x.toInt() until (b.x + b.width).toInt()).any { x ->
            (b.y.toInt() until (b.y + b.height).toInt()).any { y -> with.image.getRGB(x, y) != without.image.getRGB(x, y) }
        }
        assertTrue(differs)
    }

    @Test
    fun `on a built Full-bleed document the scrim darkens the picture behind the copy`() {
        val white = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB).also { image ->
            image.createGraphics().apply { color = Color.WHITE; fillRect(0, 0, 400, 300); dispose() }
        }
        val (document, context) = built(migasol, "fullbleed", "social-square", hero = white)
        val image = renderDocument(document, context, 1.0).image
        // The scrim is a column of the brand's primary that starts under the copy and fades out into the picture.
        val y = image.height / 20
        val underCopy = Color(image.getRGB(image.width * 3 / 10, y))
        val farRight = Color(image.getRGB(image.width - 1, y))
        assertTrue(underCopy.red < 128, "behind the copy is $underCopy")
        assertTrue(farRight.red > 230, "the far side of the picture is untouched, but is $farRight")
    }
}
