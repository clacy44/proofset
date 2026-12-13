package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.seam.tintedHero
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import java.awt.Color
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A straight seam's outline is drawn as a frame, not as a strip beside the seam: its shorter side is at least a quarter of its longer, and each of its sides at least 0.12 of the
 * window's. An outline written the length of the whole seam is laid as a frame (its span is cut to the length that makes it one); one that is cut back to keep clear of the words or
 * the product until it is a strip is not drawn, and the origin says so in one sentence.
 */
class OutlineFrameTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()

    /** The photograph of the example product with its product located in the middle: a frame is laid only where the product is known. */
    private val facts = PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.42, 0.38, 0.16, 0.24), null)
    private val located = brand.content(product, "en").copy(heroSubject = facts.heroSubject())

    /** An editorial direction whose outline is written along the whole seam: the case of a recorded design whose outline stood over the photograph's whole edge. */
    private val wholeSeam = ArtDirection(
        riders = listOf(RiderDirection(RiderKind.OUTLINE, null, Role.INK, at = 50, length = 100)),
        photo = PhotoDirection(tone = PictureTone.MONO),
        type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
        style = Style.EDITORIAL,
        density = Density.RICH
    )

    /** The photograph is tinted: a frame laid on it can be shown to read against the extremes of the tint, which a photograph of unknown colors cannot. */
    private val template: Template = run {
        val campaign = DirectionCampaign("Frame", "A frame across the whole seam.", PlanType.DIAGONAL, PictureKind.PACK_SHOT, roleColorsOf(brand.tokens))

        tintedHero(assertIs<PlanResult.Ok<Template>>(compilePlan(expandDirection(wholeSeam, campaign).plan, "outline-frame")).value, "brand:surface")
    }

    private fun built(format: String, framed: Boolean) = assertIs<BuildResult.Built>(
        buildDocumentWith(template, formats.first { it.id == format }, located, brand.tokens, exampleFonts, BuildOptions(framedOutlines = framed))
    ).document

    private fun outlinesOf(layers: List<Layer>): List<Layer.Shape> =
        layers.filterIsInstance<Layer.Shape>().filter { outlineSlot.matches(it.slot.orEmpty()) && it.fill == null }

    private fun windowOf(layers: List<Layer>): Box = layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }.let { Box(it.x, it.y, it.width, it.height) }

    private fun boxOf(layer: Layer.Shape) = Box(layer.x, layer.y, layer.width, layer.height)

    @Test
    fun `a box reads as a frame when its sides are a quarter of each other and 12 percent of the window's, and a strip or a sliver of a rule does not`() {
        val window = Box(0.0, 0.0, 600.0, 628.0)

        assertTrue(readsAsFrame(Box(510.0, 141.0, 88.0, 344.0), window), "the landscape's frame, 88 by 344")
        assertTrue(readsAsFrame(Box(0.0, 255.0, 172.0, 44.0), Box(0.0, 0.0, 300.0, 300.0)), "the half page's frame, 172 by 44")
        assertFalse(readsAsFrame(Box(510.0, 0.0, 88.0, 628.0), window), "the same outline along the whole seam is a strip: 88 by 628")
        assertFalse(readsAsFrame(Box(0.0, 382.0, 1080.0, 64.0), Box(0.0, 0.0, 1080.0, 446.0)), "a rule across the whole width of the square")
        assertFalse(readsAsFrame(Box(510.0, 141.0, 66.0, 344.0), window), "an outline cut back once is 66 across: 0.11 of the window's width")
    }

    @Test
    fun `a border of the window takes the first margin that crosses nothing, none where every margin crosses something, and none where the window is too small`() {
        val window = Box(100.0, 50.0, 600.0, 400.0)
        val stroke = 3.0
        val clearance = 2.0
        val short = 400.0
        val line4 = window.x + 0.04 * short
        val line6 = window.x + 0.06 * short

        assertEquals(Box(window.x + 16.0, window.y + 16.0, window.width - 32.0, window.height - 32.0), insetFrameOf(window, stroke, clearance, emptyList()), "nothing in the way: the first margin, 4 percent of the shorter side")
        assertEquals(Box(window.x + 24.0, window.y + 24.0, window.width - 48.0, window.height - 48.0), insetFrameOf(window, stroke, clearance, listOf(Box(line4 - 10.0, 200.0, 12.0, 40.0))), "a box across the 4 percent line: the next margin")
        assertNull(insetFrameOf(window, stroke, clearance, listOf(Box(window.x, 200.0, line6 - window.x + 20.0, 40.0))), "a box across both: none")
        assertEquals(Box(window.x + 16.0, window.y + 16.0, window.width - 32.0, window.height - 32.0), insetFrameOf(window, stroke, clearance, listOf(Box(300.0, 200.0, 100.0, 100.0))), "control: a box well inside the border is not crossed")
        val plate = Box(window.x, 200.0, line6 - window.x + 20.0, 40.0)

        assertEquals(Box(window.x + 16.0, window.y + 16.0, window.width - 32.0, window.height - 32.0), insetFrameOf(window, stroke, clearance, emptyList(), listOf(plate)), "an edge box lying across the border's line is no doubling: the line passes under it")
        assertEquals(Box(window.x + 24.0, window.y + 24.0, window.width - 48.0, window.height - 48.0), insetFrameOf(window, stroke, clearance, emptyList(), listOf(Box(line4 - 20.0, 100.0, 22.0, 200.0))), "an edge that runs along the 4 percent line for more than half its length: the next margin")
        assertEquals(Box(window.x + 16.0, window.y + 16.0, window.width - 32.0, window.height - 32.0), insetFrameOf(window, stroke, clearance, emptyList(), listOf(Box(line4 - 20.0, 0.0, 22.0, 100.0))), "control: an edge that lies along the line for under half its length (a corner brushed) is no doubling")
        assertNull(insetFrameOf(Box(0.0, 0.0, 48.0, 50.0), 2.0, 2.0, emptyList()), "a window of 48 by 50: the margins are under two strokes")
        assertNull(insetFrameOf(Box(0.0, 0.0, 600.0, 90.0), 2.0, 2.0, emptyList()), "a window 90 high: the margins are under two strokes")
        assertEquals(1.0, FRAME_LEAST_MARGIN_STROKES / 2, "the margins are tried in a fixed order")
        assertEquals(listOf(0.04, 0.06), FRAME_INSET_MARGINS)
    }

    @Test
    fun `the picture rule for a line drawn over the photograph finds no crossing of the product in a frame that was laid, and does find the crossing of one across it`() {
        val artboard = Box(0.0, 0.0, 1000.0, 1000.0)
        val facts = LabeledFacts("product 1", "hero/test", PictureFacts(1000, 1000, PictureKind.SCENE, Frac(0.25, 0.25, 0.5, 0.5), Color.WHITE))
        val product = Box(250.0, 250.0, 500.0, 500.0)
        val border = assertNotNull(insetFrameOf(artboard, 6.0, 8.0, listOf(product.padded(FRAME_PRODUCT_PAD))))

        fun crossing(box: Box): String? {
            val line = shapeLayer("rider-1-outline", ShapeKind.RECT, box.x, box.y, box.width, box.height, stroke = Stroke("#FF0000", 6.0))
            val window = HeroWindow(AspectClass.SQUARE, "test", artboard, artboard, null, null, Crop(), emptyList(), listOf(line))

            return measureHero(window, facts, Crop(), alone = true, lines = true).crossedBy
        }

        assertNull(crossing(border), "the border laid clear of the product's padded box does not cross it")
        assertNotNull(crossing(Box(300.0, 300.0, 400.0, 400.0)), "positive control: the rule does find a line that runs across the product")
    }

    @Test
    fun `a box frames something only when it stands round the window, the words or the product with an even margin, and a box against the seam does not`() {
        val window = Box(0.0, 0.0, 1080.0, 450.0)
        val least = 4.0

        assertFalse(framesSomething(Box(418.0, 382.5, 244.1, 64.3), window, emptyList(), null, least), "the square's box, 3 px from the window's foot and far from its sides")
        assertFalse(framesSomething(Box(510.0, 141.5, 88.1, 344.9), Box(0.0, 0.0, 600.0, 628.0), emptyList(), null, least), "the landscape's box against the seam")
        assertTrue(framesSomething(Box(40.0, 40.0, 1000.0, 370.0), window, emptyList(), null, least), "a border inset in the window with an even margin")
        assertFalse(framesSomething(Box(40.0, 10.0, 1000.0, 430.0), window, emptyList(), null, least), "a border whose margins are 40 and 10 is not even")
        assertTrue(framesSomething(Box(90.0, 90.0, 400.0, 200.0), window, listOf(Box(110.0, 110.0, 360.0, 160.0)), null, least), "a box round the block of words with an even margin")
        assertTrue(framesSomething(Box(90.0, 90.0, 400.0, 200.0), window, emptyList(), Box(110.0, 110.0, 360.0, 160.0), least), "a box round the product with an even margin")
        assertFalse(framesSomething(Box(90.0, 90.0, 400.0, 200.0), window, listOf(Box(90.0, 90.0, 400.0, 200.0)), null, least), "a box that touches what it holds frames nothing")
    }

    @Test
    fun `an outline written along the whole seam is laid as a strip nowhere, and as an inset frame of the window where the box it left frames nothing and the border is clear`() {
        var strips = 0
        var framed = 0
        var left = 0

        for (format in formats) {
            val without = built(format.id, framed = false)
            val with = built(format.id, framed = true)
            val window = windowOf(with.layers)

            strips += outlinesOf(without.layers).count { !readsAsFrame(boxOf(it), windowOf(without.layers)) }

            for (outline in outlinesOf(with.layers))
                assertTrue(readsAsFrame(boxOf(outline), window), "${format.id}: the outline is ${outline.width} by ${outline.height} in $window")

            if (outlinesOf(without.layers).isNotEmpty() && outlinesOf(with.layers).isNotEmpty() && outlinesOf(with.layers).none { it in outlinesOf(without.layers) }) {
                framed++
                assertEquals(LAID_NOTE, with.origin?.outlineNote, "${format.id}: a frame that was laid is told once, and not said to be left out")
            }

            if (outlinesOf(without.layers).isNotEmpty() && outlinesOf(with.layers).isEmpty()) {
                left++
                assertNotNull(with.origin?.outlineNote, "${format.id}: an outline left out is said")
            }
        }

        assertTrue(strips >= 5, "positive control: without the rule the whole-seam outline is a strip at $strips sizes")
        assertTrue(framed + left >= 8, "positive control: the outline that stands against the seam is a frame at $framed sizes or left out at $left")
        assertTrue(framed >= 1, "a box against the seam that frames nothing is laid as a frame of the window at $framed sizes")
    }

    @Test
    fun `an outline that is a strip is not drawn and the origin says so, and one that is a frame stays with no note`() {
        val document = built("social-landscape", framed = false)
        val outline = outlinesOf(document.layers).single()
        val window = windowOf(document.layers)
        val setup = layoutSetupOf(template, formats.first { it.id == "social-landscape" })

        val hero = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        val short = min(window.width, window.height)

        fun builderWith(shape: Layer.Shape, vararg plates: Layer, picture: Layer.Image = hero): LayoutBuilder {
            val builder = LayoutBuilder(setup.template, setup.format, located, brand.tokens, exampleFonts)
            builder.layers += picture
            builder.layers += shape
            builder.layers += plates

            return builder
        }

        fun plateAt(x: Double, width: Double): Layer.Shape =
            outline.copy(id = "plate", slot = "logo-plate", x = x, y = window.y + window.height / 2 - 20.0, width = width, height = 40.0, points = emptyList())
        val line4 = window.x + FRAME_INSET_MARGINS.first() * short
        val line6 = window.x + FRAME_INSET_MARGINS.last() * short

        fun borderOf(margin: Double) = Box(window.x + margin * short, window.y + margin * short, window.width - 2 * margin * short, window.height - 2 * margin * short)

        val kept = builderWith(outline.copy(x = window.x + 30.0, y = window.y + 30.0, width = window.width - 60.0, height = window.height - 60.0))
        kept.dropOutlineStrips()

        assertEquals(1, outlinesOf(kept.layers).size, "control: a frame inset in the window with an even margin stays")
        assertNull(kept.outlineNote, "control: no note")

        val stray = builderWith(outline.copy(x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9))
        stray.dropOutlineStrips()

        assertEquals(listOf(borderOf(0.04)), outlinesOf(stray.layers).map { boxOf(it) }, "a box against the seam that frames nothing is laid as a border inset 4 percent in the window")
        assertEquals(LAID_NOTE, stray.outlineNote, "a border that was laid is told once")
        assertEquals(emptyList(), stray.dropped, "and is not listed among what was left out")
        assertEquals(outline.stroke, outlinesOf(stray.layers).single().stroke, "in the outline's own stroke")
        assertEquals(outline.id, outlinesOf(stray.layers).single().id)
        assertEquals(1, stray.layers.indexOf(outlinesOf(stray.layers).single()), "it takes the place of the box it replaces, over the photograph")

        val crossed = builderWith(outline.copy(x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9), plateAt(line4 - 10.0, 12.0))
        crossed.dropOutlineStrips()

        assertEquals(listOf(borderOf(0.06)), outlinesOf(crossed.layers).map { boxOf(it) }, "a plate whose edge runs along the 4 percent line takes the next margin")

        val blocked = builderWith(outline.copy(x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9), plateAt(line4 - 10.0, 12.0), plateAt(line6 - 10.0, 12.0))
        blocked.dropOutlineStrips()

        assertEquals(emptyList(), outlinesOf(blocked.layers), "a plate edge along each margin leaves no border clear: the outline is left out")
        assertEquals("The landscape draws no outline on the seam: it would frame neither the photograph, the words nor the product.", assertNotNull(blocked.outlineNote))
        assertEquals(listOf("rider-1"), blocked.dropped.map { it.slot })

        val under = builderWith(outline.copy(x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9), plateAt(window.x, line6 - window.x + 20.0))
        under.dropOutlineStrips()

        assertEquals(listOf(borderOf(0.04)), outlinesOf(under.layers).map { boxOf(it) }, "a plate that lies across the frame's line is drawn over it: the line passes under, and the margin stays")
        assertTrue(under.layers.indexOf(outlinesOf(under.layers).single()) < under.layers.indexOfFirst { it.slot == "logo-plate" }, "and the plate is the later layer")

        val small = builderWith(
            outline.copy(x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9),
            picture = hero.copy(x = window.x, y = window.y, width = 48.0, height = 50.0)
        )
        small.dropOutlineStrips()

        assertEquals(emptyList(), outlinesOf(small.layers), "a window of 48 by 50 is too small for a frame: the outline is left out")

        val strip = builderWith(outline.copy(height = window.height))
        strip.dropOutlineStrips()

        assertEquals(emptyList(), outlinesOf(strip.layers), "the strip is not drawn")
        assertEquals("The landscape draws no outline on the seam: it would show as a strip beside the seam, not as a frame.", assertNotNull(strip.outlineNote))
        assertEquals(listOf("rider-1"), strip.dropped.map { it.slot }, "the outline left out is listed among what the build left out")
        assertEquals(emptyList(), kept.dropped, "control: a frame that stays is not listed")
    }

    /** The sentence the origin carries where a stray outline is laid as a border of the window. */
    private val LAID_NOTE = "The outline is laid as a border inside the photograph's window: on the seam it would frame nothing."

    private val landscape = formats.first { it.id == "social-landscape" }

    private fun strayLayer(slot: String = "rider-1-outline", id: String = slot): Layer.Shape {
        val document = built("social-landscape", framed = false)
        val window = windowOf(document.layers)

        return outlinesOf(document.layers).single().copy(id = id, slot = slot, x = window.x + window.width - 90.0, y = window.y + 141.5, width = 88.1, height = 344.9)
    }

    private fun landscapeBuilder(content: CreativeContent, vararg layers: Layer): LayoutBuilder {
        val document = built("social-landscape", framed = false)
        val setup = layoutSetupOf(template, landscape)
        val builder = LayoutBuilder(setup.template, setup.format, content, brand.tokens, exampleFonts)
        builder.layers += document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        builder.layers += layers

        return builder
    }

    @Test
    fun `a stray outline laid as a border is told once, and an outline left out beside it is told as another, under a slot of its own`() {
        val first = strayLayer("rider-1-outline")
        val second = strayLayer("rider-2-outline")
        val piece = strayLayer("rider-1-outline-2")

        val alone = landscapeBuilder(located, first).also { it.dropOutlineStrips() }
        assertEquals(LAID_NOTE, alone.outlineNote, "the border laid alone is told")
        assertEquals(emptyList(), alone.dropped)

        val two = landscapeBuilder(located, first, second).also { it.dropOutlineStrips() }
        assertEquals(listOf("rider-1-outline"), outlinesOf(two.layers).map { it.slot }, "the first stray is laid, the other is left out")
        assertEquals(listOf("rider-2"), two.dropped.map { it.slot })
        assertEquals("$LAID_NOTE The landscape draws no other outline on the seam: it would frame neither the photograph, the words nor the product.", two.outlineNote)
        assertFalse("draws no outline" in checkNotNull(two.outlineNote), "a note never says there is no outline where a frame is drawn")

        val pieces = landscapeBuilder(located, first, piece).also { it.dropOutlineStrips() }
        assertEquals(listOf("rider-1-outline-2"), pieces.dropped.map { it.slot }, "a piece of the rider whose outline is laid is listed under its own slot, and not as the rider's frame")

        val none = landscapeBuilder(located, second).also { it.dropOutlineStrips() }
        assertTrue(outlinesOf(none.layers).isEmpty().not(), "control: the only stray is laid")
    }

    @Test
    fun `a frame is laid only where the product is known, and a stray outline is left out as before where it is not`() {
        val stray = strayLayer()
        val unknown = brand.content(product, "en")

        val without = landscapeBuilder(unknown, stray).also { it.dropOutlineStrips() }
        assertEquals(emptyList(), outlinesOf(without.layers), "no product is located, so nothing could keep a frame off it: the outline is left out")
        assertEquals("The landscape draws no outline on the seam: it would frame neither the photograph, the words nor the product.", without.outlineNote)
        assertEquals(listOf("rider-1"), without.dropped.map { it.slot })

        val with = landscapeBuilder(located, stray).also { it.dropOutlineStrips() }
        assertEquals(1, outlinesOf(with.layers).size, "control: with the product located the same outline is laid as a border")
    }

    @Test
    fun `the frame keeps clear of a headline as it is turned, and a headline that is not turned leaves it where it was`() {
        val stray = strayLayer()
        val document = built("social-landscape", framed = false)
        val window = windowOf(document.layers)
        val line4 = window.x + FRAME_INSET_MARGINS.first() * min(window.width, window.height)
        val upright = Layer.Text(
            id = "headline", name = "Headline", slot = "headline", x = line4 + 20.0, y = window.y + window.height / 2 - 100.0, width = 20.0, height = 200.0,
            text = "Words", font = FontRef("Inter"), fontSize = 18.0, color = "#ffffff"
        )

        val flat = landscapeBuilder(located, stray, upright).also { it.dropOutlineStrips() }
        assertEquals(1, outlinesOf(flat.layers).size, "control: the box of the words as it stands is clear of the border's line")

        val tilted = landscapeBuilder(located, stray, upright.copy(rotation = 90.0)).also { it.dropOutlineStrips() }
        assertEquals(emptyList(), outlinesOf(tilted.layers), "turned a quarter, the same words reach across the line of both margins: the outline is left out")
    }

    @Test
    fun `at a built size the frame lies over the photograph and under the logo, the badge and every text and button, in the judged build and the finished one, and the proof finds no line over the product`() {
        var laid = 0

        for (format in formats) {
            val without = built(format.id, framed = false)
            val with = built(format.id, framed = true)
            val frames = outlinesOf(with.layers).filter { it !in outlinesOf(without.layers) }

            if (frames.isEmpty())
                continue

            laid++
            val finished = assertIs<BuildResult.Built>(buildDocumentFinished(template, format, located, brand.tokens, exampleFonts), format.id).document

            for ((name, document) in listOf("judged" to with, "finished" to finished)) {
                val frame = outlinesOf(document.layers).single { it.slot == frames.single().slot }
                val at = document.layers.indexOf(frame)
                val covers = document.layers.withIndex().filter { (_, layer) -> layer is Layer.Text || layer is Layer.Cta || layer is Layer.Logo || layer is Layer.Badge || layer.slot == "logo-plate" }.map { it.index }

                assertTrue(at > document.layers.indexOfFirst { it is Layer.Image && it.slot == "hero" }, "$name ${format.id}: the frame is over the photograph")
                assertTrue(covers.isNotEmpty() && covers.all { it > at }, "$name ${format.id}: the frame is under every text, button, logo, plate and badge: $at, $covers")

                // The finished build seats the logo and its plate again, so it may take the next margin of the two ([FRAME_INSET_MARGINS]): the frame of each build is laid against that build's own plate and badge.
                val window = windowOf(document.layers)
                val short = min(window.width, window.height)
                val margins = FRAME_INSET_MARGINS.map { Box(window.x + it * short, window.y + it * short, window.width - 2 * it * short, window.height - 2 * it * short) }
                val read = checkNotNull(heroWindowOf(document, layoutClassOf(template, format), format.id, layoutArtboardOf(template, format)))

                assertTrue(margins.any { boxOf(frame).let { box -> kotlin.math.abs(box.x - it.x) < 1e-6 && kotlin.math.abs(box.width - it.width) < 1e-6 && kotlin.math.abs(box.y - it.y) < 1e-6 } }, "$name ${format.id}: the frame is one of the borders of the window: ${boxOf(frame)}")
                assertNull(measureHero(read, LabeledFacts("product 1", "hero/test", facts), read.crop, alone = true, lines = true).crossedBy, "$name ${format.id}: no line crosses the product")
            }

            val found = pictureFindings(template, listOf(format), located, brand.tokens, exampleFonts, listOf(LabeledFacts("product 1", "hero/test", facts)))

            assertTrue(found.none { it.kind == Kind.LINE }, "${format.id}: no line over the product: ${found.map { it.sentence }}")
        }

        assertTrue(laid >= 1, "positive control: a frame is laid at some built size ($laid)")
    }
}
