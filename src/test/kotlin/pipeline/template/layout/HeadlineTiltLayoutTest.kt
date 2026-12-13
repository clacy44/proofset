package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TOLERANCE = 1.0

private fun CreativeDocument.headline(): Layer.Text = layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

/**
 * The headline set at an angle, in the stack and in the engine: the turned block in its column, the one rising sign, the keep-or-drop test of
 * the build and its notes, the sizes that are never tried, and a level plan that builds as it always did.
 */
class HeadlineTiltLayoutTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val content = brand.content(product, "en")
    private val formats = builtInFormats()
    private val context = RenderContext(brand.tokens, exampleFonts, { null }, Locale.ENGLISH)

    private fun format(id: String): Format = formats.first { it.id == id }

    private fun template(name: String, tilt: HeadlineTilt = HeadlineTilt.TILTED): Template {
        val reference = referenceDirections.first { it.file == name }
        val expanded = expandedPlanOf(reference)
        val direction = checkNotNull(expanded.direction)
        val plan = expanded.copy(direction = direction.copy(style = reference.style, type = direction.type.copy(tilt = tilt)))

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "tilt-$name")).value
    }

    private val bold = template("ref-3-flash")
    private val geometric = template("ref-5-red")

    private fun built(template: Template, id: String, words: CreativeContent = content): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(template, format(id), words, brand.tokens, exampleFonts)).document

    private fun columnOf(template: Template, format: Format) =
        frameOf(format).box(template.layouts.getValue(aspectClassOf(format)).stacks.first { stack -> stack.items.any { it.slot == "headline" } }.box)

    @Test
    fun `the stack sets the headline at minus 6 degrees at social-square, half-page and social-portrait, in its column and the safe area, and it rises toward its end`() {
        for (id in listOf("social-square", "half-page", "social-portrait")) {
            val format = format(id)
            val document = assertIs<BuildResult.Built>(buildAsDesigned(bold, format, content, brand.tokens, exampleFonts, tilted = true)).document
            val headline = document.headline()
            val box = turnedAbout(layerBox(headline), headline)
            val column = columnOf(bold, format)
            val safe = document.artboard.safeArea

            assertEquals(HEADLINE_TILT_ROTATION, headline.rotation, id)
            assertTrue(box.x >= column.x - TOLERANCE && box.x + box.width <= column.x + column.width + TOLERANCE, "$id: the turned box is in its column: $box in $column")
            assertTrue(box.y >= column.y - TOLERANCE && box.y + box.height <= column.y + column.height + TOLERANCE, "$id: in its column's rows: $box in $column")
            assertTrue(box.x >= safe.left - TOLERANCE && box.y >= safe.top - TOLERANCE, "$id: inside the safe area")

            val turn = AffineTransform.getRotateInstance(Math.toRadians(headline.rotation), headline.x + headline.width / 2, headline.y + headline.height / 2)
            val start = turn.transform(Point2D.Double(headline.x, headline.y), null)
            val end = turn.transform(Point2D.Double(headline.x + headline.width, headline.y), null)
            assertTrue(end.y < start.y, "$id: the end of the headline stands higher than its start")
        }
    }

    @Test
    fun `the sign is one whatever the seam does, so a geometric direction whose seam rises at its start is turned the same way`() {
        val document = built(geometric, "medium-rectangle")

        assertEquals(HEADLINE_TILT_ROTATION, document.headline().rotation)
        assertNull(document.origin?.tiltNote)
        assertEquals(-6.0, HEADLINE_TILT_ROTATION)
    }

    @Test
    fun `a one-line headline at social-portrait reserves what it takes, the smaller of the turned column and its widest line with the slack`() {
        val format = format("social-portrait")
        val document = assertIs<BuildResult.Built>(buildAsDesigned(bold, format, content.copy(headline = "Go bold"), brand.tokens, exampleFonts, tilted = true)).document
        val headline = document.headline()
        val laid = checkNotNull(measureLayer(headline, context).text)
        val column = columnOf(bold, format)
        val turned = turnedAbout(layerBox(headline), headline)
        val angle = Math.toRadians(HEADLINE_TILT_DEGREES)

        assertEquals(HEADLINE_TILT_ROTATION, headline.rotation)
        assertEquals(1, laid.lines)
        val across = (column.width - headline.height * Math.sin(angle)) / Math.cos(angle)
        assertTrue(headline.width >= laid.lineWidths.max(), "the box holds the line: ${headline.width} for a line of ${laid.lineWidths.max()}")
        assertTrue(headline.width < across - 20.0, "the box is not the whole turned column: ${headline.width} against ${across}")
        assertTrue(turned.width <= column.width + TOLERANCE, "the turned box is no wider than the column: ${turned.width} in ${column.width}")
        assertEquals(headline.width * Math.sin(angle) + headline.height * Math.cos(angle), turned.height, 0.5, "the box is what the fit reserves")
    }

    @Test
    fun `a strip and a wide banner under 200 px are never tried, and their documents are the level build with no note`() {
        for (template in listOf(bold, geometric))
            for (id in listOf("leaderboard", "large-leaderboard", "mobile-banner", "large-mobile-banner")) {
                val document = built(template, id)

                assertEquals(0.0, document.headline().rotation, id)
                assertNull(document.origin?.tiltNote, id)
                assertEquals(built(template.planReading(), id), document, id)
            }
    }

    @Test
    fun `a level plan builds every size as the build always did`() {
        for (name in listOf("ref-3-flash", "ref-5-red")) {
            val level = template(name, HeadlineTilt.LEVEL)

            for (format in formats)
                assertEquals(floorDecided(level, format, content, brand.tokens, exampleFonts).second, buildDocument(level, format, content, brand.tokens, exampleFonts), name + " " + format.id)
        }
    }

    @Test
    fun `a size whose headline would shrink under the share stays level with a note, and is turned when the share is the default of 80 percent`() {
        val format = format("social-square")
        val level = built(bold.planReading(), "social-square")
        val kept = assertIs<BuildResult.Built>(tiltDecided(bold, format, content, brand.tokens, exampleFonts)).document
        val strict = assertIs<BuildResult.Built>(tiltDecided(bold, format, content, brand.tokens, exampleFonts, keep = 0.95)).document

        assertEquals(HEADLINE_TILT_ROTATION, kept.headline().rotation, "at 80 percent the square is turned")
        assertNull(kept.origin?.tiltNote)
        assertEquals(0.0, strict.headline().rotation, "at 95 percent the same size stays level")
        assertEquals(level.copy(origin = level.origin?.copy(tiltNote = strict.origin?.tiltNote)), strict)
        assertTrue(assertNotNull(strict.origin?.tiltNote).startsWith("The headline stays level:"), strict.origin.tiltNote)
        assertTrue(strict.origin.tiltNote.orEmpty().contains("95 percent"), strict.origin.tiltNote)
        assertEquals(0.80, TILT_KEEP)
    }

    @Test
    fun `a headline that takes fewer lines turned is kept, at a size that still keeps four fifths`() {
        val decided = built(bold, "half-page")

        assertEquals(HEADLINE_TILT_ROTATION, decided.headline().rotation, decided.origin?.tiltNote)
        assertNull(decided.origin?.tiltNote)
    }

    private val custom = Format("tilt-test", "Tilt test", FormatGroup.CUSTOM, 1000, 700)

    private fun synthetic(rotation: Double, subheadlineAt: Double, picture: Layer.Image? = null, color: String = "#000000"): CreativeDocument {
        fun text(slot: String, words: String, y: Double, turn: Double) = Layer.Text(
            id = slot, name = slot, slot = slot, x = 100.0, y = y, width = 800.0, height = if (slot == "headline") 200.0 else 100.0,
            rotation = turn, text = words, font = FontRef("brand:display", 700), fontSize = 80.0, align = HAlign.LEFT, color = color
        )

        return CreativeDocument(
            artboard = Artboard(width = 1000, height = 700, background = "#FFFFFF", safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
            layers = listOfNotNull(picture, text("headline", "Make mornings golden today", 100.0, rotation), text("subheadline", "Fresh every day", subheadlineAt, 0.0))
        )
    }

    @Test
    fun `the tilted build is dropped when it adds a copy too close finding, and kept when it adds none`() {
        val ink = measureLayer(synthetic(0.0, subheadlineAt = 300.0).headline(), context).bounds
        val close = synthetic(0.0, subheadlineAt = ink.y + ink.height + 10.0)
        val turnedClose = synthetic(-6.0, subheadlineAt = ink.y + ink.height + 10.0)

        assertEquals(emptyList(), overlapProblems(close, context, custom), "the level pair keeps its distance")
        val fault = assertNotNull(tiltFault(close, BuildResult.Built(turnedClose), custom, context, 0.0))
        assertTrue(fault.startsWith("The headline stays level:") && fault.contains("copy too close"), fault)
        assertNull(tiltFault(synthetic(0.0, subheadlineAt = 450.0), BuildResult.Built(synthetic(-6.0, subheadlineAt = 450.0)), custom, context, 0.0), "a turned headline far from every other piece adds no finding")
    }

    @Test
    fun `the tilted build is dropped when its turned box reaches a tinted photograph that the words do not read on`() {
        val gray = "#808080"
        val picture = Layer.Image(
            id = "hero", name = "hero", slot = "hero", x = 700.0, y = 40.0, width = 200.0, height = 50.0, asset = "hero/proof",
            tone = ImageTone(ToneMode.TINTED, gray, 100)
        )
        val level = synthetic(0.0, subheadlineAt = 450.0, picture = picture, color = gray)
        val turned = synthetic(-6.0, subheadlineAt = 450.0, picture = picture, color = gray)

        assertEquals(emptyList(), tintGroundProblems(level, context), "level, the picture does not reach the words")
        assertTrue(assertNotNull(tiltFault(level, BuildResult.Built(turned), custom, context, 0.0)).contains("tinted photograph"))
    }

    @Test
    fun `the tilted build is dropped when it would take more lines than the level one, and kept when it takes fewer`() {
        val base = synthetic(0.0, subheadlineAt = 450.0)
        val room = base.copy(artboard = base.artboard.copy(width = 4000))
        val narrow = room
        val wide = room.copy(layers = room.layers.map { if (it.slot == "headline") (it as Layer.Text).copy(width = 3000.0) else it })

        assertEquals("The headline stays level: turned, it would take 2 lines and it takes 1 level.", tiltFault(wide, BuildResult.Built(narrow), custom, context, 0.0))
        assertNull(tiltFault(narrow, BuildResult.Built(wide), custom, context, 0.0), "fewer lines turned are kept")
        assertNull(tiltFault(wide, BuildResult.Built(wide), custom, context, 0.0), "the same number of lines is kept")
    }

    @Test
    fun `a headline that stays level because the turned build would leave out a line says which line in plain words`() {
        val level = synthetic(0.0, subheadlineAt = 450.0)
        val legal = (level.layers.last() as Layer.Text).copy(id = "legal", name = "legal", slot = "legal")
        val withLegal = level.copy(layers = level.layers + legal)

        assertEquals(
            "The headline stays level: turned, it would leave out the subheadline, which is drawn level.",
            tiltFault(level, BuildResult.Built(level.copy(layers = level.layers.filter { it.slot != "subheadline" })), custom, context, 0.0)
        )
        assertEquals(
            "The headline stays level: turned, it would leave out the subheadline, the legal line, which are drawn level.",
            tiltFault(withLegal, BuildResult.Built(withLegal.copy(layers = withLegal.layers.filter { it.slot == "headline" })), custom, context, 0.0)
        )
    }

    @Test
    fun `the tilted build is dropped when it does not fit or when it would shrink under the share, and the note says which`() {
        val level = synthetic(0.0, subheadlineAt = 450.0)
        val failed = BuildResult.Failed(LayoutFailure("t", "f", "p", "en", "headline", "no room", null, null))
        val wide = level.copy(layers = level.layers.map { if (it.slot == "headline") (it as Layer.Text).copy(width = 3000.0) else it })
        val smaller = wide.copy(layers = wide.layers.map { if (it.slot == "headline") (it as Layer.Text).copy(fontSize = 60.0) else it })

        assertEquals("The headline stays level: turned, it does not fit this size.", tiltFault(level, failed, custom, context, TILT_KEEP))
        assertEquals(
            "The headline stays level: turned, it would be set at 60 px and it is set at 80 px level, under the 80 percent it keeps.",
            tiltFault(wide, BuildResult.Built(smaller), custom, context, TILT_KEEP)
        )
    }

    @Test
    fun `the plan's own measures read the level headline, and a level template reads as it is`() {
        assertTrue(bold.layouts.values.any { layout -> layout.stacks.flatMap { it.items }.any { it.style.tilt } })
        assertTrue(bold.planReading().layouts.values.none { layout -> layout.stacks.flatMap { it.items }.any { it.style.tilt } })
        assertTrue(bold.planReading().story?.stacks.orEmpty().flatMap { it.items }.none { it.style.tilt })

        val level = template("ref-3-flash", HeadlineTilt.LEVEL)
        assertEquals(level.layouts, level.planReading().layouts)
        assertEquals(level.story, level.planReading().story)
    }

    private val located: CreativeContent by lazy {
        content.copy(heroSubject = measurePicture(ImageIO.read(Path.of(product.picture).toFile())).heroSubject())
    }

    @Test
    fun `the crop that heroCropAt gives is the crop of the build that is drawn, at every size that has a window, and the flag says which build that is`() {
        var compared = 0

        for (format in formats) {
            val setup = layoutSetupOf(bold, format)
            val spec = setup.template.layouts[aspectClassOf(setup.format)]?.hero ?: continue
            val drawn = built(bold, format.id, located).layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" } ?: continue
            val crop = heroCropAt(bold, format, located, brand.tokens, exampleFonts, Crop(spec.focusX, spec.focusY, spec.zoom))

            assertEquals(drawn.crop, crop, format.id)
            compared++
        }

        assertTrue(compared >= 10, "the crop is compared at $compared sizes")

        // The control: the flag follows the build that is drawn. It is set where the headline is turned, and not where it stays level or is never tried.
        assertTrue(drawnTilted(bold, format("social-square"), located, brand.tokens, exampleFonts))
        assertTrue(!drawnTilted(bold, format("leaderboard"), located, brand.tokens, exampleFonts))
        assertTrue(!drawnTilted(bold.planReading(), format("social-square"), located, brand.tokens, exampleFonts))
    }

    @Test
    fun `a tilted story keeps its angle through the plan's own story layout and through the virtual frame, in the story's safe band`() {
        val short = located.copy(headline = "Own the climb")
        assertNotNull(bold.story, "the plan has a story layout of its own")

        for ((label, template) in listOf("own layout" to bold, "virtual frame" to bold.copy(story = null)))
            for (words in listOf(located, short)) {
                val document = built(template, "story", words)
                val headline = document.headline()
                val ink = turnedAbout(measureLayer(headline, context).bounds, headline)
                val safe = document.artboard.safeArea

                assertEquals(HEADLINE_TILT_ROTATION, headline.rotation, "$label with ${words.headline}: ${document.origin?.tiltNote}")
                assertNull(document.origin?.tiltNote, label)
                assertTrue(ink.y >= safe.top - TOLERANCE && ink.y + ink.height <= document.artboard.height - safe.bottom + TOLERANCE, "$label: the turned ink is in the safe band: $ink")

                // The controls: the same story with the angle left out of the plan, and with a share no tilt can keep, is level.
                val level = built(template.planReading(), "story", words)
                assertEquals(0.0, level.headline().rotation, label)
                val strict = assertIs<BuildResult.Built>(tiltDecided(template, format("story"), words, brand.tokens, exampleFonts, keep = 1.5)).document
                assertEquals(0.0, strict.headline().rotation, label)
                assertTrue(strict.origin?.tiltNote.orEmpty().contains("150 percent"), strict.origin?.tiltNote)
            }
    }

    private fun legalGap(document: CreativeDocument): Double {
        val cta = document.layers.filterIsInstance<Layer.Cta>().first { it.slot == "cta" }
        val legal = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }

        return legal.y - (cta.y + cta.height)
    }

    @Test
    fun `a turned headline in an upright size with the legal line following is compared with a level twin whose legal line follows its own stack`() {
        for (id in listOf("half-page", "social-portrait")) {
            val format = format(id)
            val short = minOf(format.width, format.height).toDouble()
            val level = built(bold.planReading(), id)
            val decided = built(bold, id)

            assertEquals(HEADLINE_TILT_ROTATION, decided.headline().rotation, "$id: the headline is turned: ${decided.origin?.tiltNote}")
            val near = max(FOLLOW_GAP * short, FOLLOW_GAP_FLOOR_PX) + 1.0
            assertTrue(legalGap(level) in 0.0..near, "$id: the level twin's legal line stands under its button: ${legalGap(level)}")
            assertTrue(legalGap(decided) in 0.0..near, "$id: so does the tilted build's, under its own stack's end: ${legalGap(decided)}")
            assertEquals(level.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }.fontSize, decided.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }.fontSize, "$id: the legal line keeps its size")
        }

        // The control: the turned headline changes where the stack ends, and the legal line still stands the same gap under its button.
        for (id in listOf("half-page", "social-portrait")) {
            val level = built(bold.planReading(), id).layers.filterIsInstance<Layer.Cta>().first { it.slot == "cta" }
            val decided = built(bold, id).layers.filterIsInstance<Layer.Cta>().first { it.slot == "cta" }

            assertTrue(abs(level.y - decided.y) > 1.0, "control, $id: the button stands elsewhere in the tilted build: ${level.y} against ${decided.y}")
        }
    }

    @Test
    fun `the options a test hands to a build reach the tilted build too, and a size that is never tried is built once`() {
        fun traced(template: Template, id: String): Int {
            val trace = mutableListOf<String>()
            assertIs<BuildResult.Built>(buildDocumentWith(template, format(id), content, brand.tokens, exampleFonts, BuildOptions(cornerTrace = trace)))

            return trace.size
        }

        val level = traced(bold.planReading(), "half-page")

        assertTrue(level > 0, "control: the level build writes a trace")
        assertTrue(traced(bold, "half-page") > level, "the level build and the tilted one both write to the sink")
        assertEquals(traced(bold.planReading(), "leaderboard"), traced(bold, "leaderboard"), "a size that is never tried is built once")
    }
}
