package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.check.document.CheckInput
import io.github.clacy44.creative.pipeline.check.document.documentChecks
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.judgedFaults
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The saved plans of the three Strideon designs of a live run, as stored, and the copy and the photograph's recorded box they were drawn with. */
private val designs = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

private val locale = Locale.forLanguageTag("en")

private class Design(
    val name: String,
    val template: Template,
    val built: Built
)

private fun designOf(name: String): Design {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
    val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
    val brand = galleryBrands.first { it.id == "strideon" }
    val subject = strideon.first().facts.heroSubject()
    val contents = brand.locales.map { brand.content(brand.productIds.first(), it).copy(heroSubject = subject) }.flatMap { listOf(it, limitCopy(it)) }
    val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value

    return Design(name, template, Built(name, template, brand.tokens, contents))
}

private val formats = builtInFormats()

/** Every size of [design] that lays out, with its document; the copy of the campaign in English. */
private fun documentsOf(design: Design): List<Pair<Format, CreativeDocument>> = formats.mapNotNull { format ->
    val built = buildDocumentFinished(design.template, format, design.built.contents.first(), design.built.tokens, exampleFonts)

    (built as? BuildResult.Built)?.let { format to it.document }
}

/**
 * The rules that the live run's critics measured in pixels, held on the three Strideon designs of that run (their saved plans, the gallery brand's copy and the photograph's
 * recorded box) at every size: the logo's plate stands inside the frame and the safe area with its margin, the legal line keeps its gap under the button, a subheadline does not
 * end on one word, and no eyebrow, subheadline or badge is drawn under 8 px.
 */
class LogoAndWordsRulesTest {
    private val all = designs.map { designOf(it) }

    @Test
    fun `the plate of a logo is never nearer an edge than the floor at any size of the three designs, and where the room was taken its padding is whole`() {
        var plates = 0
        var roomed = 0
        val faults = mutableListOf<String>()

        for (design in all)
            for ((format, document) in documentsOf(design)) {
                val plate = document.layers.firstOrNull { it.slot == "logo-plate" } ?: continue
                val edge = max(4.0, 0.02 * min(format.width, format.height))
                val frames = listOf(plate.x, plate.y, format.width - plate.x - plate.width, format.height - plate.y - plate.height)
                plates++

                if (frames.any { it < edge - 0.01 })
                    faults += "${design.name} ${format.id}: the plate is nearer an edge than $edge px: $frames"

                val tookRoom = document.origin?.plateNote?.contains("keeps its padding") == true

                if (tookRoom) {
                    roomed++

                    // A logo that shared an edge with the words is seated off it by the plate's least padding at most, so it shares none now and its plate keeps that least and not the whole padding.
                    if (isLopsided(document) && !sharesEdgeWithWords(document) && lacksLeastAtEdge(document))
                        faults += "${design.name} ${format.id}: the room was taken, the logo shares no edge with the words, and the plate is still under its least padding"
                }
            }

        assertTrue(plates >= 40, "positive control: $plates plates")
        assertTrue(roomed >= 3, "positive control: the room is taken at $roomed sizes")
        assertEquals(emptyList(), faults)
    }

    private fun synthetic(plate: Box, logo: Box = Box(20.0, 20.0, 60.0, 20.0)): CreativeDocument {
        fun shape(box: Box) = Layer.Shape(id = "logo-plate", name = "Logo plate", slot = "logo-plate", x = box.x, y = box.y, width = box.width, height = box.height, shape = ShapeKind.RECT)

        return CreativeDocument(
            artboard = Artboard(width = 300, height = 250, safeArea = Insets(10.0, 10.0, 10.0, 10.0)),
            layers = listOf(
                shape(plate),
                Layer.Logo(id = "logo", name = "Logo", slot = "logo", x = logo.x, y = logo.y, width = logo.width, height = logo.height)
            )
        )
    }

    @Test
    fun `a plate cut short by the clamp at any one of the four edges is lopsided, and one with its padding on every side is not`() {
        // A frame 300 by 250 has a floor of 5 px; a logo 60 by 20 wants 9 px of padding to each side and 6 above and below.
        val whole = synthetic(Box(91.0, 94.0, 78.0, 32.0), Box(100.0, 100.0, 60.0, 20.0))
        val left = synthetic(Box(5.0, 94.0, 71.0, 32.0), Box(7.0, 100.0, 60.0, 20.0))
        val right = synthetic(Box(224.0, 94.0, 71.0, 32.0), Box(233.0, 100.0, 60.0, 20.0))
        val top = synthetic(Box(91.0, 5.0, 78.0, 28.0), Box(100.0, 7.0, 60.0, 20.0))
        val bottom = synthetic(Box(91.0, 217.0, 78.0, 28.0), Box(100.0, 223.0, 60.0, 20.0))

        assertEquals(false, isLopsided(whole), "whole")
        assertEquals(true, isLopsided(left), "left")
        assertEquals(true, isLopsided(right), "right")
        assertEquals(true, isLopsided(top), "top")
        assertEquals(true, isLopsided(bottom), "bottom")
    }

    private fun contextOf(design: Design): RenderContext = RenderContext(design.built.tokens, exampleFonts, { null }, locale)

    private fun squareOf(design: Design): CreativeDocument =
        (buildDocument(design.template, formats.first { it.id == "social-square" }, design.built.contents.first(), design.built.tokens, exampleFonts) as BuildResult.Built).document

    @Test
    fun `each quantity the keep rule compares refuses a trial that is otherwise no worse`() {
        val design = all.first()
        val format = formats.first { it.id == "social-square" }
        val content = design.built.contents.first()
        val context = contextOf(design)
        val document = plateAsDrawn(design.template, squareOf(design), content)
        val origin = checkNotNull(document.origin)
        val reference = judgedFaults(design.template, format, content, document, context)
        val noWorse = { trial: CreativeDocument -> finishRefusal(design.template, document, reference, document, trial, content, format, context) == null }
        fun changing(layer: Layer, to: Layer) = document.copy(layers = document.layers.map { if (it === layer) to else it })

        val headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
        val eyebrow = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "eyebrow" }
        val legal = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }
        val logo = document.layers.filterIsInstance<Layer.Logo>().first()
        val plate = document.layers.filterIsInstance<Layer.Shape>().first { it.slot == "logo-plate" }
        val hero = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        val subject = subjectBox(checkNotNull(content.heroSubject), Box(hero.x, hero.y, hero.width, hero.height), hero.crop)
        assertTrue(gapOf(document) != null && subject.width > 0.0, "positive control: the square has a legal line under its button and a located product")
        assertTrue(noWorse(document), "the same build is no worse")

        assertEquals(false, noWorse(changing(headline, headline.copy(fontSize = headline.fontSize - 1.0))), "a smaller line")
        assertEquals(false, noWorse(changing(headline, headline.copy(height = headline.height + 2.0))), "a taller line")
        assertEquals(false, noWorse(document.copy(origin = origin.copy(squeezed = origin.squeezed + SqueezedSlot("headline", 10.0, 12.0)))), "a line newly squeezed")
        assertEquals(false, noWorse(document.copy(origin = origin.copy(dropped = origin.dropped + DroppedSlot("rider-1", "no place", DropKind.NO_ROOM)))), "a rider newly left out")
        assertEquals(false, noWorse(document.copy(layers = document.layers.map { if (it === hero) hero.copy(x = hero.x + 1.0) else it })), "a picture that moved")
        val button = document.layers.filterIsInstance<Layer.Cta>().first()
        assertEquals(false, noWorse(changing(legal, legal.copy(y = button.y + button.height + 5.0))), "a legal line nearer the button than the floor")
        assertTrue((gapOf(document) ?: 0.0) - 5.0 >= FOLLOW_GAP_FLOOR_PX, "positive control: 5 px nearer the button is still over the floor")
        assertTrue(
            finishRefusal(design.template, document, reference, document, changing(legal, legal.copy(y = legal.y - 5.0)), content, format, context) != "words, legal gap, left out, squeezed, pictures or layers",
            "a legal line nearer the button but still over the floor is not refused for its gap"
        )
        assertEquals(false, noWorse(document.copy(layers = document.layers.toMutableList().also { it[1] = document.layers[2]; it[2] = document.layers[1] })), "layers in another order")

        val crowded = changing(eyebrow, eyebrow.copy(x = logo.x, y = logo.y))
        assertTrue(overlapProblems(crowded, context, format).size > overlapProblems(document, context, format).size, "positive control: the eyebrow on the logo is copy too close")
        assertEquals(false, noWorse(crowded), "copy newly too close")
        assertEquals(
            true,
            finishRefusal(design.template, document, reference, document, crowded, content, format, context)?.startsWith("a finding the judged build does not have: copy too close"),
            "copy newly too close is refused through the judges' own finding"
        )
        assertEquals(false, noWorse(changing(eyebrow, eyebrow.copy(x = -40.0))), "text newly outside the safe area")
        assertEquals(false, noWorse(changing(plate, plate.copy(x = subject.x, y = subject.y))), "the plate over more of the product")
        assertEquals(false, noWorse(changing(logo, logo.copy(x = subject.x, y = subject.y))), "the logo over more of the product")
    }

    @Test
    fun `a trial that sets words on a tinted photograph they do not read on is refused`() {
        val answer = referenceDirections.first { it.file == "ref-2-navy" }.answer
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.FULLBLEED)).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "tint-navy")).value
        val brand = exampleBrands.first()
        val content = brand.content(brand.products.first(), "en")
        val format = formats.first { it.id == "social-landscape" }
        val context = brand.context("en")
        val document = plateAsDrawn(template, (buildDocument(template, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document, content)
        val headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
        val trial = document.copy(layers = document.layers.map { if (it === headline) headline.copy(color = "brand:primary") else it })
        val reference = judgedFaults(template, format, content, document, context)

        assertEquals(null, finishRefusal(template, document, reference, document, document, content, format, context), "the same build is no worse")
        assertTrue(tintGroundProblems(trial, context).size > tintGroundProblems(document, context).size, "positive control: the words in the tint's own color are not read on it")
        assertEquals(true, finishRefusal(template, document, reference, document, trial, content, format, context)?.startsWith("a finding the judged build does not have"))
    }

    private fun insideRounded(plate: Layer, radius: Double, x: Double, y: Double): Boolean {
        val nearX = x.coerceIn(plate.x + radius, max(plate.x + radius, plate.x + plate.width - radius))
        val nearY = y.coerceIn(plate.y + radius, max(plate.y + radius, plate.y + plate.height - radius))

        return hypot(x - nearX, y - nearY) <= radius + 0.01
    }

    @Test
    fun `the four corners of the logo stand inside the rounded shape of its plate at every size of the three designs`() {
        var checked = 0
        var flush = 0
        val faults = mutableListOf<String>()

        for (design in all)
            for ((format, document) in documentsOf(design)) {
                val plate = document.layers.filterIsInstance<Layer.Shape>().firstOrNull { it.slot == "logo-plate" } ?: continue
                val logo = document.layers.filterIsInstance<Layer.Logo>().first()
                checked++

                if (plate.x >= logo.x - 0.5 || plate.y >= logo.y - 0.5 || plate.x + plate.width <= logo.x + logo.width + 0.5 || plate.y + plate.height <= logo.y + logo.height + 0.5)
                    flush++

                val corners = listOf(logo.x to logo.y, logo.x + logo.width to logo.y, logo.x to logo.y + logo.height, logo.x + logo.width to logo.y + logo.height)

                if (corners.any { (x, y) -> !insideRounded(plate, plate.cornerRadius, x, y) })
                    faults += "${design.name} ${format.id}: a corner of the logo is outside the plate of radius ${plate.cornerRadius}"
            }

        assertTrue(checked >= 40, "positive control: $checked plates")
        assertTrue(flush >= 1, "positive control: $flush plates are cut flush to the logo on a side")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `the review's checks find nothing on a finished build that they do not find on the unfinished one, at every size of the three designs`() {
        val brand = galleryBrands.first { it.id == "strideon" }
        var finishedFails = 0
        val faults = mutableListOf<String>()

        for (design in all) {
            val context = RenderContext(design.built.tokens, exampleFonts, brand.images, locale)
            val content = design.built.contents.first()

            fun failures(document: CreativeDocument): Set<String> {
                val copy = document.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }.map { it.id }.toSet()
                val input = CheckInput(document, renderDocument(document, context, 1.0), renderDocument(document, context, 1.0, copy), context)

                return documentChecks(input).filter { it.status.name != "PASS" }.map { it.check + " " + it.layerId }.toSet()
            }

            for (format in formats) {
                val before = (buildDocument(design.template, format, content, design.built.tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
                val after = (buildDocumentFinished(design.template, format, content, design.built.tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
                val was = failures(before)
                val now = failures(after)
                finishedFails += now.size
                faults += (now - was).map { "${design.name} ${format.id}: $it" }
            }
        }

        // Every check documentChecks runs: required_content, missing_image, missing_glyphs, text_overflow, copy_spacing, safe_area, text_contrast, logo_min_size, logo_readable,
        // font_fallback, image_resolution, layout_dropped and text_squeezed.
        assertEquals(emptyList(), faults)
        println("review checks on the finished builds of three Strideon designs: $finishedFails failures in all, none new")
    }

    private fun gapOf(document: CreativeDocument): Double? {
        val button = document.layers.firstOrNull { it is Layer.Cta } ?: return null
        val legal = document.layers.firstOrNull { it.slot == "legal" } ?: return null
        val under = legal.y >= button.y + button.height - 0.5 && legal.x < button.x + button.width && button.x < legal.x + legal.width

        return if (under) legal.y - (button.y + button.height) else null
    }

    @Test
    fun `the legal line of a finished build stands no nearer its button than the floor, or than the build before it where that was nearer, and at least 10 px under it at both skyscrapers`() {
        var pairs = 0
        var narrowBefore = 0
        val faults = mutableListOf<String>()

        for (design in all)
            for ((format, document) in documentsOf(design)) {
                val gap = gapOf(document) ?: continue
                val plain = (buildDocument(design.template, format, design.built.contents.first(), design.built.tokens, exampleFonts) as? BuildResult.Built)?.document?.let { gapOf(it) } ?: continue

                pairs++

                if (plain < FOLLOW_GAP_FLOOR_PX - 0.01)
                    narrowBefore++

                if (gap < minOf(plain, FOLLOW_GAP_FLOOR_PX) - 0.01)
                    faults += "${design.name} ${format.id}: the legal line is $gap px under the button, it was $plain"

                if (format.id in setOf("skyscraper", "wide-skyscraper") && gap < FOLLOW_GAP_FLOOR_PX - 0.01)
                    faults += "${design.name} ${format.id}: the legal line is $gap px under the button"
            }

        assertTrue(pairs >= 20, "positive control: $pairs pairs")
        assertTrue(narrowBefore > 0, "positive control: $narrowBefore pairs stand nearer than the floor before the finish")
        println("legal gaps: $pairs pairs, $narrowBefore nearer than $FOLLOW_GAP_FLOOR_PX px before the finish")
        assertEquals(emptyList(), faults)
    }

    /** Whether the last line of [layer], drawn in [lineWidths], is the text's last word alone. */
    private fun endsOnOneWord(design: Design, layer: Layer.Text, lineWidths: List<Double>): Boolean {
        val word = layer.text.trim().substringAfterLast(' ')
        val alone = measureText(word, layer.font, layer.fontSize, 100_000.0, RenderContext(design.built.tokens, exampleFonts, { null }, locale), layer.lineHeight, layer.letterSpacing) ?: return false

        return lineWidths.size > 1 && abs(lineWidths.last() - alone.width) <= 1.0
    }

    /** The subheadline of the first build of [design] at [format], before any finishing trial; null where the size does not lay out or has none. */
    private fun unfinishedSubheadline(design: Design, format: Format): Layer.Text? {
        val built = buildDocument(design.template, format, design.built.contents.first(), design.built.tokens, exampleFonts)

        return (built as? BuildResult.Built)?.document?.layers?.filterIsInstance<Layer.Text>()?.firstOrNull { it.slot == "subheadline" }
    }

    @Test
    fun `no subheadline of two lines or more ends on a single word at any size of the three designs`() {
        var longer = 0
        var oneWordBefore = 0
        val faults = mutableListOf<String>()

        for (design in all) {
            val context = RenderContext(design.built.tokens, exampleFonts, { null }, locale)

            for ((format, document) in documentsOf(design)) {
                val before = unfinishedSubheadline(design, format)

                if (before != null && endsOnOneWord(design, before, measureLayer(before, context).text?.lineWidths.orEmpty()))
                    oneWordBefore++

                val layer = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" } ?: continue
                val widths = measureLayer(layer, context).text?.lineWidths.orEmpty()

                if (widths.size > 1)
                    longer++

                if (endsOnOneWord(design, layer, widths))
                    faults += "${design.name} ${format.id}: the last line is one word: $widths"
            }
        }

        assertTrue(longer >= 15, "positive control: $longer subheadlines of two lines or more")
        assertTrue(oneWordBefore > 0, "positive control: $oneWordBefore subheadlines of the unfinished build end on one word")
        println("subheadlines: $longer of two lines or more in the finished builds, $oneWordBefore ending on one word before the finish")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `no eyebrow, subheadline or badge of the three designs is drawn under 8 px at any size`() {
        var words = 0
        val faults = mutableListOf<String>()

        for (design in all) {
            val context = RenderContext(design.built.tokens, exampleFonts, { null }, locale)

            for ((format, document) in documentsOf(design))
                for (layer in document.layers.filter { it is Layer.Text && it.slot in setOf("eyebrow", "subheadline") || it is Layer.Badge }) {
                    val size = measureLayer(layer, context).text?.fontSize ?: continue
                    words++

                    if (size < 8.0)
                        faults += "${design.name} ${format.id} ${layer.slot}: $size px"
                }
        }

        assertTrue(words >= 60, "positive control: $words lines")
        assertEquals(emptyList(), faults)
    }
}
