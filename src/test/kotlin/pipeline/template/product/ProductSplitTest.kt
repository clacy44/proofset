package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.document.trackOverrides
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.draw.contained
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.Failed
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.migasol
import java.awt.Color
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SPLIT_BACKDROP = "backdrop/hot-cake-mix"
private val squareCut = ProductCut("cutout/hot-cake-mix", 1254, 1254, 430, 363, 392, 707)

private val content = migasol.content(migasol.products[0], "en")

private fun splitContent(cut: ProductCut = squareCut, backdrop: String = SPLIT_BACKDROP) = content.copy(
    product = cut,
    backdrop = backdrop
)

private fun build(template: String, formatId: String, content: CreativeContent): CreativeDocument =
    buildDocument(
        builtInTemplate(template)!!,
        builtInFormats().single { it.id == formatId },
        content,
        migasol.tokens,
        exampleFonts
    )
        .let { (it as? Built)?.document ?: error("did not build: ${(it as Failed).failure}") }

private fun CreativeDocument.layer(id: String): Layer = layers.single { it.id == id }

private fun CreativeDocument.ids(): List<String> = layers.map { it.id }

private fun Layer.box() = Box(x, y, width, height)

private val Box.centerX get() = x + width / 2
private val Box.centerY get() = y + height / 2

private fun assertBox(expected: Box, actual: Box, tolerance: Double = 1e-6, what: String = "box") {
    val off = listOf(
        expected.x - actual.x,
        expected.y - actual.y,
        expected.width - actual.width,
        expected.height - actual.height
    )
    assertTrue(off.all { abs(it) <= tolerance }, "$what: expected $expected, got $actual")
}

/**
 * Where [cut] stands in [window] when the window shows its canvas as a cover picture does: the arithmetic of the
 * renderer's cover crop, written out again.
 */
private fun standingPlace(window: Box, crop: Crop, cut: ProductCut): Box {
    val ratio = max(window.width / cut.canvasWidth, window.height / cut.canvasHeight) * max(crop.zoom, 1.0)
    val shownWidth = window.width / ratio
    val shownHeight = window.height / ratio
    val left = (crop.focusX * cut.canvasWidth - shownWidth / 2).coerceIn(0.0, max(0.0, cut.canvasWidth - shownWidth))
    val top = (crop.focusY * cut.canvasHeight - shownHeight / 2).coerceIn(0.0, max(0.0, cut.canvasHeight - shownHeight))
    return Box(
        window.x + (cut.x - left) * ratio,
        window.y + (cut.y - top) * ratio,
        cut.width * ratio,
        cut.height * ratio
    )
}

/** A picture of one flat color, or with a rectangle of another inside a transparent frame. */
private fun flat(width: Int, height: Int, color: Color) = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { image ->
    image.createGraphics().apply { this.color = color; fillRect(0, 0, width, height); dispose() }
}

private const val BLOCK_WIDTH = 100

private const val BLOCK_HEIGHT = 175

private fun transparentWithBlock() = BufferedImage(
    BLOCK_WIDTH,
    BLOCK_HEIGHT,
    BufferedImage.TYPE_INT_ARGB
).also { image ->
    image.createGraphics().apply {
        this.color = Color.RED
        fillRect(BLOCK_WIDTH / 5, BLOCK_HEIGHT / 5, BLOCK_WIDTH - 2 * (BLOCK_WIDTH / 5), BLOCK_HEIGHT - 2 * (BLOCK_HEIGHT / 5))
        dispose()
    }
}

/**
 * The product alone and its backdrop as two layers: the built-in templates' windows, the placement and the rebuilds of
 * a document that holds them.
 */
class ProductSplitTest {
    @Test
    fun `arch at social-square builds backdrop then product in the hero's place, and null product or backdrop builds what it always did`() {
        val format = builtInFormats().single { it.id == "social-square" }
        val template = builtInTemplate("arch")!!
        val spec = template.layouts.getValue(aspectClassOf(format.width, format.height)).hero!!
        val doc = build("arch", "social-square", splitContent())
        val whole = build("arch", "social-square", content)

        // The Backdrop is the template's window: its box, crop, mask and stroke, holding the backdrop picture.
        val backdrop = doc.layer("backdrop") as ImageLayer
        val window = frameOf(format).box(spec.box)
        assertBox(window, backdrop.box(), what = "backdrop")
        assertEquals(Crop(spec.focusX, spec.focusY, spec.zoom), backdrop.crop)
        assertEquals(spec.mask, backdrop.mask)
        assertNotNull(backdrop.stroke)
        assertEquals(SPLIT_BACKDROP, backdrop.asset)
        assertEquals(ImageFit.COVER, backdrop.fit)
        assertEquals("backdrop", backdrop.slot)
        assertEquals(LinkField.BACKDROP, backdrop.link)

        // The two stand one after the other where the hero stood, and there is no hero.
        val at = doc.ids().indexOf("backdrop")
        assertEquals("product", doc.layers[at + 1].id)
        assertEquals(whole.ids().indexOf("hero"), at)
        assertTrue(doc.layers.none { it.id == "hero" || it.slot == "hero" || it.link == LinkField.HERO })
        assertEquals(whole.ids().filter { it != "hero" }, doc.ids().filter { it != "backdrop" && it != "product" })

        // The product is placed last, in the clear part of its window (ProductClear.kt), at the shape of the cut-out
        // whatever it stood at in its photograph: the same box for two cut-outs of one shape, inside the room (the arch
        // on the artboard, shrunk to 0.94), and no more than a tenth short of the largest the room holds at that shape.
        val room = productRoom(window, spec.mask, Box(0.0, 0.0, format.width.toDouble(), format.height.toDouble()))!!
        val product = doc.layer("product") as ImageLayer
        assertTrue(
            room.contains(product.x, product.y, product.width, product.height),
            "the carton is inside the room: ${product.box()}"
        )
        assertEquals(
            squareCut.width.toDouble() / squareCut.height,
            product.width / product.height,
            1e-3,
            "the carton keeps its shape"
        )
        val grown = Box(
            product.box().centerX - product.width * 0.55,
            product.box().centerY - product.height * 0.55,
            product.width * 1.1,
            product.height * 1.1
        )
        assertFalse(room.contains(grown.x, grown.y, grown.width, grown.height), "a tenth larger would not fit the room")
        // The same shape (the same width to height) cut from another place in its photograph, so that the one height is
        // exact, not rounded two ways.
        val inside = ProductCut("cutout/inside", 1254, 1254, 500, 300, 392, 707)
        val other = build("arch", "social-square", splitContent(inside)).layer("product")
        assertEquals(product.height, other.height, 1e-6, "another cut-out of the same shape is the same height")
        assertEquals(product.width, other.width, 1.0, "and within a pixel of the same width")
        assertEquals(ImageFit.CONTAIN, product.fit)
        assertEquals(squareCut.asset, product.asset)
        assertEquals(null, product.mask)
        assertEquals(null, product.stroke)
        assertEquals("product", product.slot)
        assertEquals(LinkField.PRODUCT, product.link)
        assertEquals(emptyList(), validateDocument(doc))

        // With only one of the two set the build is the one-photograph build, to the byte.
        assertEquals(
            encodeDocument(whole),
            encodeDocument(build("arch", "social-square", content.copy(product = squareCut)))
        )
        assertEquals(
            encodeDocument(whole),
            encodeDocument(build("arch", "social-square", content.copy(backdrop = SPLIT_BACKDROP)))
        )
    }

    @Test
    fun `an oversized cut-out lies inside the window's outline and the artboard in every template and size`() {
        val oversized = ProductCut("cutout/oversized", 1000, 1000, 100, 50, 800, 900)
        var checked = 0
        var shrunk = 0
        val outside = mutableListOf<String>()
        for (template in builtInTemplates()) for (format in builtInFormats()) {
            val layout = template.layouts.getValue(aspectClassOf(format.width, format.height))
            val doc = (buildDocument(template, format, splitContent(oversized), migasol.tokens, exampleFonts) as? Built)?.document
                ?: error("${template.id} ${format.id} did not build")
            if (layout.hero == null) {
                assertTrue(
                    doc.layers.none { it.slot == "backdrop" || it.slot == "product" },
                    "${template.id} ${format.id} has no window"
                )
                continue
            }
            val backdrop = doc.layer("backdrop") as ImageLayer
            val product = doc.layer("product") as ImageLayer
            val outline = backdrop.mask?.let { shapePath(it.shape, backdrop.box(), it.cornerRadius, it.points) }
                ?: Rectangle2D.Double(backdrop.x, backdrop.y, backdrop.width, backdrop.height)
            val room = Area(outline).apply { intersect(Area(Rectangle2D.Double(0.0, 0.0, format.width.toDouble(), format.height.toDouble()))) }
            // 0.5 px of tolerance: the box shrunk by that much on every side must be inside.
            val inside = room.contains(product.x + 0.5, product.y + 0.5, product.width - 1.0, product.height - 1.0)
            if (!inside || product.width < 1.0 || product.height < 1.0) outside += "${template.id} ${format.id}: ${product.box()}"
            // The cut-out as it stood does not fit the room in most sizes; that the engine moved or shrank it is what
            // the check is about.
            val stood = standingPlace(backdrop.box(), backdrop.crop, oversized)
            if (!room.contains(stood.x, stood.y, stood.width, stood.height)) shrunk++
            checked++
        }
        val withWindow = builtInTemplates().sumOf { template -> builtInFormats().count { template.layouts.getValue(
            aspectClassOf(it.width, it.height)
        ).hero != null } }
        assertEquals(withWindow, checked)
        assertTrue(checked >= 60 && shrunk >= checked / 2, "checked $checked pairs, of which $shrunk needed the fit")
        assertTrue(outside.isEmpty(), outside.take(10).joinToString("\n"))
    }

    /**
     * A saved document of the one-photograph kind in which the person moved the headline and added two layers of their
     * own, one under the photograph and one on top.
     */
    private fun editedOnePhotograph(): Pair<CreativeDocument, List<Layer>> {
        val built = build("arch", "social-square", content)
        val under = ShapeLayer(
            id = "own-under",
            name = "Under",
            x = 10.0,
            y = 10.0,
            width = 50.0,
            height = 50.0,
            shape = ShapeKind.RECT,
            fill = SolidFill("#336699")
        )
        val over = ShapeLayer(
            id = "own-over",
            name = "Over",
            x = 70.0,
            y = 20.0,
            width = 40.0,
            height = 40.0,
            shape = ShapeKind.ELLIPSE,
            fill = SolidFill("#993366")
        )
        val withOwn = built.layers.toMutableList().apply {
            add(indexOfFirst { it.id == "hero" }, under)
            add(over)
        }
        val moved = withOwn.map { if (it.id == "headline") (it as TextLayer).copy(x = it.x + 17.0, y = it.y + 9.0, text = "Moved words") else it }
        val saved = trackOverrides(built.copy(layers = withOwn), built.copy(layers = moved))
        return saved to listOf(under, over)
    }

    @Test
    fun `a one-photograph document rebuilt with split content puts backdrop then product where the hero stood and keeps the person's edits`() {
        val (
        saved,
        own
    ) = editedOnePhotograph()
        val rebuilt = mergeRebuild(build("arch", "social-square", splitContent()), saved)

        val heroAt = saved.ids().indexOf("hero")
        assertEquals(listOf("backdrop", "product"), rebuilt.ids().subList(heroAt, heroAt + 2))
        assertTrue(rebuilt.layers.none { it.id == "hero" || it.slot == "hero" })
        assertEquals(saved.ids().filter { it != "hero" }, rebuilt.ids().filter { it != "backdrop" && it != "product" })
        assertTrue("own-under" in rebuilt.ids().subList(0, heroAt) && rebuilt.ids().indexOf("own-over") > heroAt + 1)

        own.forEach { assertEquals(it, rebuilt.layer(it.id)) }
        val headline = rebuilt.layer("headline") as TextLayer
        val before = saved.layer("headline") as TextLayer
        assertEquals(listOf(before.x, before.y, "Moved words"), listOf(headline.x, headline.y, headline.text))
        assertEquals(before.overrides, headline.overrides)
        assertEquals(emptyList(), validateDocument(rebuilt))
    }

    @Test
    fun `a split document keeps the person's box for the product through a new cut-out and the product itself through a new backdrop`() {
        val first = build("arch", "social-square", splitContent())
        val product = first.layer("product") as ImageLayer
        val chosen = product.copy(x = 640.0, y = 500.0, width = 250.0, height = 250.0)
        val saved = trackOverrides(first, first.copy(layers = first.layers.map { if (it.id == "product") chosen else it }))

        // Another cut-out, as for every size: another picture with another shape and place in its canvas.
        val other = ProductCut("cutout/other", 800, 1000, 100, 120, 600, 300)
        val recut = mergeRebuild(build("arch", "social-square", splitContent(other)), saved).layer("product") as ImageLayer
        assertBox(chosen.box(), recut.box(), what = "the person's box")
        assertEquals(other.asset, recut.asset)
        assertEquals(ImageFit.CONTAIN, recut.fit)
        assertEquals(setOf("height", "width", "x", "y"), recut.overrides)

        // Drawn CONTAIN inside that box: a 2:1 picture in a square box fills its width and leaves the top and bottom to
        // what lies behind.
        val images = ImageSource { ref ->
            when (ref) {
                other.asset -> flat(200, 100, Color.RED)
                SPLIT_BACKDROP -> flat(1254, 1254, Color.BLUE)
                else -> null
            }
        }
        val onlyPictures = mergeRebuild(build("arch", "social-square", splitContent(other)), saved)
            .layers
            .map { it.id }
            .filter { it != "background" && it != "backdrop" && it != "product" }
            .toSet()
        val rendered = renderDocument(
            mergeRebuild(build("arch", "social-square", splitContent(other)), saved),
            RenderContext(migasol.tokens, exampleFonts, images, Locale.ENGLISH),
            1.0,
            onlyPictures
        ).image
        val drawn = contained(2.0, recut.box(), HAlign.CENTER)
        val center = Color(
            rendered.getRGB((drawn.x + drawn.width / 2).toInt(), (drawn.y + drawn.height / 2).toInt()),
            true
        )
        assertEquals(Color.RED, center)
        val above = Color(
            rendered.getRGB((recut.x + recut.width / 2).toInt(), (recut.y + (drawn.y - recut.y) / 2).toInt()),
            true
        )
        assertEquals(Color.BLUE, above, "the box's top stays empty: the picture is contained, not covered")

        // Another backdrop: the product layer is the saved one, untouched, and the Backdrop holds the new picture.
        val rebackdropped = mergeRebuild(
            build("arch", "social-square", splitContent(backdrop = "backdrop/other")),
            saved
        )
        assertEquals(saved.layer("product"), rebackdropped.layer("product"))
        assertEquals("backdrop/other", (rebackdropped.layer("backdrop") as ImageLayer).asset)
    }

    @Test
    fun `a split document rebuilt with one-photograph content puts the hero where the two stood`() {
        val first = build("arch", "social-square", splitContent())
        val ownAbove = ShapeLayer(
            id = "own-above",
            name = "Above",
            x = 5.0,
            y = 5.0,
            width = 30.0,
            height = 30.0,
            shape = ShapeKind.RECT,
            fill = SolidFill("#112233")
        )
        val withOwn = first.copy(
            layers = first.layers.toMutableList().apply { add(indexOfFirst { it.id == "product" } + 1, ownAbove) }
        )
        val saved = trackOverrides(first, withOwn)

        val rebuilt = mergeRebuild(build("arch", "social-square", content), saved)
        val at = saved.ids().indexOf("backdrop")
        assertEquals("hero", rebuilt.layers[at].id)
        assertEquals("own-above", rebuilt.layers[at + 1].id)
        assertTrue(rebuilt.layers.none { it.slot == "backdrop" || it.slot == "product" })
        assertEquals(saved.ids().filter { it != "backdrop" && it != "product" }, rebuilt.ids().filter { it != "hero" })
        assertEquals(ownAbove, rebuilt.layer("own-above"))
        assertEquals(emptyList(), validateDocument(rebuilt))
    }

    @Test
    fun `a cut-out with transparency is drawn whole over the backdrop, which shows through its transparent part`() {
        val cut = ProductCut("cutout/block", 1000, 1000, 300, 150, 400, 700)
        val doc = build("arch", "social-square", splitContent(cut))
        val product = doc.layer("product") as ImageLayer
        val images = ImageSource { ref ->
            when (ref) {
                cut.asset -> transparentWithBlock()
                SPLIT_BACKDROP -> flat(1000, 1000, Color(0x20, 0x80, 0x40))
                else -> null
            }
        }
        val ctx = RenderContext(migasol.tokens, exampleFonts, images, Locale.ENGLISH)
        val shown = doc.layers
            .map { it.id }
            .filter { it != "background" && it != "backdrop" && it != "product" }
            .toSet()
        val with = renderDocument(doc, ctx, 1.0, shown).image
        val without = renderDocument(doc, ctx, 1.0, shown + "product").image

        val rim = (product.x + product.width * 0.05).toInt() to (product.y + product.height * 0.05).toInt()
        assertEquals(255, Color(with.getRGB(rim.first, rim.second), true).alpha)
        assertEquals(
            without.getRGB(rim.first, rim.second),
            with.getRGB(rim.first, rim.second),
            "the backdrop shows through the transparent rim"
        )
        val center = with.getRGB((product.x + product.width / 2).toInt(), (product.y + product.height / 2).toInt())
        assertEquals(Color.RED.rgb, center, "the block of the cut-out is drawn over the backdrop")
        // Whole: the block spans the middle three fifths of the box on each axis, so its edges are where the box's
        // edges, shrunk by a fifth, put them.
        val atX = { share: Double -> with.getRGB((product.x + product.width * share).toInt(), (product.y + product.height * 0.5).toInt()) }
        val atY = { share: Double -> with.getRGB((product.x + product.width * 0.5).toInt(), (product.y + product.height * share).toInt()) }
        assertEquals(listOf(Color.RED.rgb, Color.RED.rgb, Color.RED.rgb, Color.RED.rgb), listOf(atX(0.25), atX(0.75), atY(0.25), atY(0.75)), "the block is whole")
        assertTrue(listOf(atX(0.15), atX(0.85), atY(0.15), atY(0.85)).none { it == Color.RED.rgb }, "outside the block is transparent, not red")
    }
    @Test
    fun `the product has a soft shadow of the artboard's shorter side and the backdrop has none`() {
        for ((formatId, u) in listOf("social-square" to 1080.0, "story" to 1080.0, "leaderboard" to 90.0)) {
            val doc = build("arch", formatId, splitContent())
            val product = doc.layer("product") as ImageLayer
            val shadow = assertNotNull(product.shadow, "the product of $formatId has a shadow")
            assertEquals(Shadow("#000000", 0.0, u * 0.012, u * 0.03, 0.28), shadow, formatId)
            assertNull((doc.layer("backdrop") as ImageLayer).shadow, "the backdrop of $formatId has none")
            assertEquals(emptyList(), validateDocument(doc))
        }
        // The one-photograph build has no shadow anywhere, and writes no shadow field.
        assertTrue(
            build("arch", "social-square", content).layers.filterIsInstance<ImageLayer>().none { it.shadow != null }
        )
        assertFalse("\"shadow\"" in encodeDocument(build("arch", "social-square", content)))
    }

    @Test
    fun `a person's change to the product's shadow, or switching it off, stays through a rebuild, and an untouched shadow follows the build`() {
        val first = build("arch", "social-square", splitContent())
        val product = first.layer("product") as ImageLayer
        fun saved(shadow: Shadow?) = trackOverrides(first, first.copy(layers = first.layers.map { if (it.id == "product") product.copy(shadow = shadow) else it }))

        val off = saved(null)
        assertEquals(setOf("shadow"), off.layer("product").overrides)
        assertNull((mergeRebuild(first, off).layer("product") as ImageLayer).shadow, "switched off stays off")
        assertNull((mergeRebuild(build("arch", "social-square", splitContent(backdrop = "backdrop/other")), off).layer("product") as ImageLayer).shadow)
        val otherCut = ProductCut("cutout/other", 1000, 1000, 250, 200, 500, 600)
        val recut = mergeRebuild(build("arch", "social-square", splitContent(otherCut)), off).layer("product") as ImageLayer
        assertEquals("cutout/other", recut.asset, "the new cut-out arrives")
        assertNull(recut.shadow, "switched off stays off with a new cut-out")

        val stronger = product.shadow!!.copy(opacity = 0.6, blur = 5.0)
        val changed = saved(stronger)
        assertEquals(stronger, (mergeRebuild(first, changed).layer("product") as ImageLayer).shadow, "a changed shadow stays")
        assertEquals(stronger, (mergeRebuild(build("arch", "social-square", splitContent(otherCut)), changed).layer("product") as ImageLayer).shadow, "a changed shadow stays with a new cut-out")

        // Nothing touched: no override, and a document stored before the shadow existed gets the build's shadow at the
        // next rebuild.
        val untouched = trackOverrides(first, first)
        assertEquals(emptySet(), untouched.layer("product").overrides)
        val before = first.copy(layers = first.layers.map { if (it.id == "product") product.copy(shadow = null) else it })
        assertEquals(product.shadow, (mergeRebuild(first, before).layer("product") as ImageLayer).shadow)
    }

    @Test
    fun `a design switch that also changes the picture keeps the person's layer above the product and a deleted picture deleted`() {
        val built = build("arch", "social-square", content)
        val over = ShapeLayer(
            id = "own-over",
            name = "Over",
            x = 70.0,
            y = 20.0,
            width = 40.0,
            height = 40.0,
            shape = ShapeKind.ELLIPSE,
            fill = SolidFill("#993366")
        )
        val withOver = built.copy(
            layers = built.layers.toMutableList().apply { add(indexOfFirst { it.id == "hero" } + 1, over) }
        )
        val saved = trackOverrides(built, withOver)

        // The layer that stood directly above the hero stands above the product, not under the opaque backdrop.
        val switched = mergeRebuild(build("orbit", "social-square", splitContent()), saved)
        assertTrue(switched.ids().indexOf("own-over") > switched.ids().indexOf("product"), switched.ids().toString())
        assertEquals(emptyList(), validateDocument(switched))

        // A hero the person deleted stays deleted: neither the backdrop nor the product comes back.
        val deleted = trackOverrides(built, built.copy(layers = built.layers.filter { it.id != "hero" }))
        assertTrue("hero" in deleted.removedSlots)
        val deletedSwitched = mergeRebuild(build("orbit", "social-square", splitContent()), deleted)
        assertTrue(
            deletedSwitched.layers.none { it.slot == "backdrop" || it.slot == "product" || it.slot == "hero" },
            deletedSwitched.ids().toString()
        )
    }

    @Test
    fun `an asset override on the hero does not reach the backdrop, and deleting the whole picture is respected in both directions`() {
        val built = build("arch", "social-square", content)
        val hero = built.layer("hero") as ImageLayer

        // (i) The person's own photograph in the hero is not the backdrop's picture.
        val replaced = trackOverrides(built, built.copy(layers = built.layers.map { if (it.id == "hero") hero.copy(asset = "photo/person") else it }))
        assertTrue("asset" in (replaced.layer("hero") as ImageLayer).overrides)
        val backdrop = mergeRebuild(build("arch", "social-square", splitContent()), replaced).layer("backdrop") as ImageLayer
        assertEquals(SPLIT_BACKDROP, backdrop.asset)
        assertEquals(emptySet(), backdrop.overrides)

        // (ii) A deleted hero blocks the backdrop and the product; once it is no longer recorded as deleted, both come
        // back, backdrop first.
        val deleted = trackOverrides(built, built.copy(layers = built.layers.filter { it.id != "hero" }))
        assertTrue("hero" in deleted.removedSlots)
        val split = build("arch", "social-square", splitContent())
        assertTrue(mergeRebuild(split, deleted).layers.none { it.slot == "backdrop" || it.slot == "product" })
        val restored = mergeRebuild(split, deleted.copy(removedSlots = deleted.removedSlots - "hero"))
        assertEquals("product", restored.layers[restored.ids().indexOf("backdrop") + 1].id)

        // (iii) Both layers of a split document deleted block the hero; one of them deleted does not.
        val firstSplit = build("arch", "social-square", splitContent())
        val bothDeleted = trackOverrides(
            firstSplit,
            firstSplit.copy(layers = firstSplit.layers.filter { it.slot != "backdrop" && it.slot != "product" })
        )
        assertEquals(setOf("backdrop", "product"), bothDeleted.removedSlots.toSet())
        assertTrue(mergeRebuild(build("arch", "social-square", content), bothDeleted).layers.none { it.slot == "hero" })
        val productDeleted = trackOverrides(
            firstSplit,
            firstSplit.copy(layers = firstSplit.layers.filter { it.slot != "product" })
        )
        val heroBack = mergeRebuild(build("arch", "social-square", content), productDeleted)
        assertEquals(firstSplit.ids().indexOf("backdrop"), heroBack.ids().indexOf("hero"))
        assertTrue(heroBack.layers.none { it.slot == "backdrop" || it.slot == "product" })
    }
}
