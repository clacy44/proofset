package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The product of a split creative stands in the clear part of its window (ProductClear.kt): after the words, the badge
 * and the logo, and clear of a shape drawn over the picture. The window here is the top 70 percent of the artboard,
 * full width, with a ground-colored panel over its lower part whose top edge rises 18 degrees from left to right (the
 * design angle) across the whole width: the cut of the owner's reference 5.
 */
class ProductClearTest {
    private fun format(id: String): Format = builtInFormats().single { it.id == id }

    private val sizes = listOf("social-square", "half-page", "social-portrait", "story").map(::format)

    /**
     * The arch template of [format]'s shape with the window and the cut written over it, so that the words, the button
     * and the logo are the engine's own.
     */
    private fun cutTemplate(format: Format, mask: Mask? = null): Template {
        val base = builtInTemplate("arch")!!
        val shape = aspectClassOf(format.width, format.height)
        val layout = base.layouts.getValue(shape)
        val rise = tan(Math.toRadians(18.0)) * format.width / (0.35 * format.height)
        val cut = ShapeSpec(
            slot = "cut",
            name = "Cut",
            shape = ShapeKind.POLYGON,
            box = BoxSpec("0w", "0.35h", "1w", "0.35h"),
            points = listOf(Point(0.0, rise), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0)),
            fill = FillSpec(color = "brand:surface"),
            aboveHero = true
        )
        val hero = checkNotNull(layout.hero).copy(box = BoxSpec("0w", "0h", "1w", "0.7h"), mask = mask, stroke = null)
        // The words are set under the window, so that what the product keeps clear of is the cut, the logo and the
        // badge.
        val stacks = layout.stacks.mapIndexed { index, stack -> if (index == 0) stack.copy(box = if (format.id == "story") BoxSpec("0.06w", "0.69h", "0.88w", "0.14h") else BoxSpec("0.06w", "0.72h", "0.88w", "0.2h")) else stack }
        return base.copy(layouts = base.layouts + (shape to layout.copy(hero = hero, shapes = listOf(cut), stacks = stacks)))
    }

    private fun build(template: Template, format: Format, example: SplitExample = splitExamples.first()): Built {
        val content = example.content("en").copy(badge = listOf("NEW"))
        return assertIs(
            buildDocument(template, format, content, example.brand.tokens, exampleFonts),
            "${template.id} ${format.id}"
        )
    }

    private inline fun <reified T> assertIs(value: Any?, message: String): T {
        assertTrue(value is T, message + ": " + value)
        return value
    }

    private fun Built.layer(slot: String): ImageLayer = document.layers.filterIsInstance<ImageLayer>().first { it.slot == slot }

    private fun Box.area(): Area = Area(Rectangle2D.Double(x, y, width, height))

    private fun Built.cutArea(): Area = document.layers
        .filterIsInstance<ShapeLayer>()
        .first { it.slot == "cut" }
        .let {
            Area(shapePath(it.shape, Box(it.x, it.y, it.width, it.height), it.cornerRadius, it.points))
        }

    private fun Area.meets(other: Area): Boolean = Area(this).apply { intersect(other) }.isEmpty.not()

    @Test
    fun `a full-width 18 degree cut over the backdrop leaves the product clear of it, at 40 percent of the window's shorter side or more`() {
        for (format in sizes) for (example in splitExamples) {
            val built = build(cutTemplate(format), format, example)
            val product = built.layer("product")
            val window = built.layer("backdrop")
            val label = "${format.id} ${example.brand.id}/${example.product.id}"
            assertTrue(!Box(product.x, product.y, product.width, product.height).area().meets(built.cutArea()), "$label: the product meets the cut")
            assertTrue(max(product.width, product.height) >= 0.40 * min(window.width, window.height), "$label: the product is ${product.width} x ${product.height} in a window of ${window.width} x ${window.height}")
        }
    }

    @Test
    fun `where the product stood it would have been under the cut in some size, so that it is the rule that moves it`() {
        var crossed = 0
        for (format in sizes) {
            val built = build(cutTemplate(format), format)
            val window = built.layer("backdrop")
            val stood = placeProduct(
                Box(window.x, window.y, window.width, window.height),
                window.crop,
                window.mask,
                checkNotNull(splitExamples.first().content("en").product),
                Box(0.0, 0.0, format.width.toDouble(), format.height.toDouble())
            )
            if (stood.area().meets(built.cutArea())) crossed++
        }
        assertTrue(crossed >= 2, "the cut crosses where the product stood in only $crossed of ${sizes.size} sizes")
    }

    @Test
    fun `the product box never meets the extent of a text, the button, the badge or the logo, and lies inside the window's mask on the artboard`() {
        val ellipse = Mask(ShapeKind.ELLIPSE)
        for (format in sizes) for (mask in listOf(null, ellipse)) {
            val built = build(cutTemplate(format, mask), format)
            val example = splitExamples.first()
            val context = example.brand.context("en")
            val product = built.layer("product")
            val box = Box(product.x, product.y, product.width, product.height)
            val label = "${format.id} ${if (mask == null) "rectangle" else "ellipse"}"
            val others = built.document.layers.mapNotNull { layer ->
                when (layer) {
                    is TextLayer, is CtaLayer -> measureLayer(layer, context).bounds
                    is BadgeLayer, is LogoLayer -> Box(layer.x, layer.y, layer.width, layer.height)
                    else -> null
                }
            }
            assertTrue(others.isNotEmpty(), "$label: positive control, the words are found")
            others.forEach { assertTrue(!box.area().meets(it.area()), "$label: the product $box meets $it") }
            val window = built.layer("backdrop")
            val outline = mask?.let { shapePath(it.shape, Box(window.x, window.y, window.width, window.height), it.cornerRadius, it.points) } ?: Rectangle2D.Double(window.x, window.y, window.width, window.height)
            val room = Area(outline).apply { intersect(Area(Rectangle2D.Double(0.0, 0.0, format.width.toDouble(), format.height.toDouble()))) }
            assertTrue(room.contains(box.x, box.y, box.width, box.height), "$label: the product $box is not inside the window")
        }
    }

    @Test
    fun `the same copy and size always give the same place`() {
        for (format in sizes) {
            val first = build(cutTemplate(format), format).layer("product")
            val second = build(cutTemplate(format), format).layer("product")
            assertEquals(first, second, format.id)
            assertNotNull(first.asset)
        }
    }
}
