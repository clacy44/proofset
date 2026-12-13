package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawWindowCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_EMPTY_BAND
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.bandMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The room the recorded skyscraper's band is read to: 17.5 percent with the words at the foot, 9.9 percent in the middle (before the spread of the words' gaps, 34.1 and 17.9). */
private const val BAND_TOLERANCE = 0.005

/**
 * The relay of the picture's window for every picture whose product box the studio knows, in any mix: the recorded first answers
 * of the live run's refused campaigns, expanded and taken through the stages the judging runs (the fit of the words, the clearing of the
 * full photographs, the fit of the windows), show every product whole in each class and at the story, where some window of the law's
 * range does, and each window laid anew is told as a mend.
 */
@Tag("slow")
class KnownProductsRelayTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val content = brand.content(product, "en")

    private fun answerOf(name: String) = directedAnswerOf("/known-products/$name.json")

    /** The plan of the recorded answer as the judging takes it to the fit of the windows. */
    private fun worded(name: String, pictures: List<LabeledFacts>): AcceptedPlan =
        wordedAnswer(name, pictures, "known-$name", formats, content, brand.tokens)

    private fun cuts(accepted: AcceptedPlan, pictures: List<LabeledFacts>): List<Pair<AspectClass, String?>> =
        pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, pictures)
            .filter { it.kind == Kind.CUT }
            .map { it.shape to it.label }
            .distinct()

    /** [name] taken to the fit of the windows: cut in some class as written, and then cut in none, with each class it changed told. */
    private fun relayed(name: String, pictures: List<LabeledFacts>) {
        val words = worded(name, pictures)
        val before = cuts(words, pictures)
        assertTrue(before.isNotEmpty(), "positive control: $name as written has a product cut: $before")

        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, pictures)
        assertEquals(emptyList(), cuts(fit.accepted, pictures), name)

        val told = fit.mends.filter { it.kind == MendKind.WINDOW_CUT }
        val classes = told.mapNotNull { it.shape }.toSet()
        assertEquals(before.map { it.first }.toSet(), classes, "$name: each class that was cut is told: ${told.map { it.sentence }}")
        assertTrue(told.all { it.sentence.contains("so that the whole product shows") }, told.map { it.sentence }.toString())
    }

    @Test
    fun `Strideon's five recorded answers that were cut show both products whole at the skyscraper and wherever else they were cut`() {
        for (name in listOf("strideon-1", "strideon-2", "strideon-3", "gstrideon-1", "gstrideon-2"))
            relayed(name, strideon)
    }

    @Test
    fun `Veil Lab's three recorded answers show the scene's product and the pack whole in the story, the portrait and the strip`() {
        for (name in listOf("veil-oai-1", "veil-oai-2", "veil-gem-2"))
            relayed(name, veilLab)
    }

    @Test
    fun `the square of an inset beside the words stays as written where even the widest window of the law cuts the product`() {
        val words = worded("gstrideon-3", strideon)
        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, strideon)

        assertEquals(listOf(AspectClass.SQUARE to "product 2"), cuts(fit.accepted, strideon))
        assertEquals(words.plan.layouts.square, fit.accepted.plan.layouts.square)
        assertEquals(emptyList(), fit.mends)
    }

    @Test
    fun `a square whose window beside the words cuts a wide product takes the photograph across the frame's width`() {
        val words = worded("gstrideon-3", flatStrideon)
        assertTrue(cuts(words, flatStrideon).any { it.first == AspectClass.SQUARE }, "positive control: the square is cut as written")

        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, flatStrideon)
        val told = fit.mends.filter { it.shape == AspectClass.SQUARE && it.kind == MendKind.WINDOW_CUT }

        assertEquals(emptyList(), cuts(fit.accepted, flatStrideon))
        assertEquals(1, told.size, fit.mends.map { it.sentence }.toString())
        assertTrue(told.single().sentence.contains("across the frame's width"), told.single().sentence)
        assertEquals(GRID, checkNotNull(fit.accepted.plan.layouts.square.picture).area.w)
    }

    @Test
    fun `a square whose window across the frame cuts a tall product takes the photograph beside the words`() {
        val words = worded("strideon-1", scorchline)
        assertTrue(cuts(words, scorchline).any { it.first == AspectClass.SQUARE }, "positive control: the square as written cuts a product")
        assertEquals(GRID, checkNotNull(words.plan.layouts.square.picture).area.w)

        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, scorchline)
        val told = fit.mends.filter { it.shape == AspectClass.SQUARE && it.kind == MendKind.WINDOW_CUT }

        assertEquals(emptyList(), cuts(fit.accepted, scorchline).filter { it.first == AspectClass.SQUARE })
        assertEquals(1, told.size, fit.mends.map { it.sentence }.toString())
        assertTrue(told.single().sentence.contains("beside the words"), told.single().sentence)
        assertEquals(GRID, checkNotNull(fit.accepted.plan.layouts.square.picture).area.h)
    }

    private fun bandShare(plan: LayoutPlan, pictures: List<LabeledFacts>): Double {
        val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "known-band")).value

        return measuredShare(compiled, pictures)
    }

    /** The longest empty band of the skyscrapers as [bandShare] reads it, with the words' gaps not spread: each skyscraper is built with [BuildOptions] that leave the spread off. */
    private fun unspreadShare(plan: LayoutPlan, pictures: List<LabeledFacts>): Double {
        val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "known-band")).value
        val shown = content.heroedBy(pictures)

        return formats.filter { aspectClassOf(it) == AspectClass.SKYSCRAPER }.maxOf { format ->
            val built = assertIs<BuildResult.Built>(buildDocumentWith(compiled, format, shown, brand.tokens, exampleFonts, BuildOptions(spreadWords = false)))

            bandMeasure(built.document, AspectClass.SKYSCRAPER, "${format.name} ${format.width}x${format.height}").share
        }
    }

    private fun measuredShare(template: Template, pictures: List<LabeledFacts>): Double {
        val measured = measurePictureRules(template, formats, content, brand.tokens, exampleFonts, pictures)

        return measured.bands.filter { it.shape == AspectClass.SKYSCRAPER }.maxOf { it.share }
    }

    @Test
    fun `a skyscraper whose headline cannot grow with its room keeps the window and shares the free rows above and below the words`() {
        val words = worded("strideon-2", strideon)
        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, strideon)
        val direction = checkNotNull(words.plan.direction)
        val resolved = resolveSystem(direction, mutableListOf()).forPicture(PictureKind.SCENE)
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon)
        val headlines = lawWindowCells(AspectClass.SKYSCRAPER, resolved).filter { it < 7 }.map { cells ->
            val plan = mendPlan(words.plan.withLayout(AspectClass.SKYSCRAPER, laidAt(AspectClass.SKYSCRAPER, resolved, cells))).plan
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "known-room")).value

            meter.read(template, AspectClass.SKYSCRAPER).filter { !it.isLimit }.map { it.headline }
        }

        assertEquals(1, headlines.distinct().size, "the headline is the same at every window of the law that leaves it room: $headlines")

        val layout = fit.accepted.plan.layouts.skyscraper
        val told = fit.mends.single { it.shape == AspectClass.SKYSCRAPER }
        assertEquals(4, checkNotNull(layout.picture).area.h)
        assertEquals(TextValign.MIDDLE, layout.text.valign)
        // The sentence is told only where the sizes of the class are measured to stand so (MiddleHolds.kt): on this head the ground above the words and under them differ by 7 px at 160 by 600 and 10 px at 120 by 600, under the row of 50 px.
        assertTrue("middle of the rows between the window and the legal line" in told.sentence, told.sentence)
        assertTrue(middleHolds(fit.accepted.template, AspectClass.SKYSCRAPER, formats, content, brand.tokens, exampleFonts, strideon), "the measure the sentence waits for holds on this head")
        val others = formats.filter { aspectClassOf(it) != AspectClass.SKYSCRAPER }
        assertFalse(middleHolds(fit.accepted.template, AspectClass.SKYSCRAPER, others, content, brand.tokens, exampleFonts, strideon), "control: with no size of the class built, nothing is measured and the sentence is not told")
        val foot = fit.accepted.plan.with(AspectClass.SKYSCRAPER, layout.copy(text = layout.text.copy(valign = TextValign.BOTTOM)))
        val shared = bandShare(fit.accepted.plan, strideon)
        val single = bandShare(foot, strideon)
        // A skyscraper groups its words (layout/WordsSpread.kt): no gap grows past twice the largest the stack has of its own, and the stack stands in the middle of its column
        // whatever its alignment, so the room is left above and under the words and no longer spread between them. With the words at the foot the band falls from 0.341 only
        // to 0.168 (it was 0.175 when the room was spread over the gaps), and with them in the middle it is the same 0.168 (it was 0.099). The plan above is what it was,
        // because the reading of the words' height takes the spread off.
        assertEquals(0.168, single, BAND_TOLERANCE, "with the words at the foot the empty band is $single of the skyscraper")
        assertTrue(single < PICTURE_MAX_EMPTY_BAND, "with the words at the foot the band is $single, under what is a fault")

        val unspread = unspreadShare(foot, strideon)
        assertTrue(unspread >= PICTURE_MAX_EMPTY_BAND, "positive control: with the words at the foot and no spread the band is $unspread")
        assertEquals(0.341, unspread, BAND_TOLERANCE, "the foot as it was measured before the spread")
        assertEquals(0.168, shared, BAND_TOLERANCE, "with the words in the middle the longest empty band is $shared, from $single")
        assertEquals(single, shared, BAND_TOLERANCE, "the grouped words stand in the middle whichever way the plan aligns them")
        assertEquals(emptyList(), pictureFindings(fit.accepted.template, formats, content, brand.tokens, exampleFonts, strideon).map { it.kind })

        val untouched = AspectClass.entries.filter { shape -> fit.mends.none { it.shape == shape } }

        for (shape in untouched)
            assertEquals(words.plan.layouts[shape]?.text, fit.accepted.plan.layouts[shape]?.text, "$shape was laid by the law and stays")
    }

    @Test
    fun `the spread of the words' gaps is no part of what the plan reads of them, so the relay of the skyscraper is what it was`() {
        val words = worded("strideon-2", strideon)
        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, strideon)
        val template = fit.accepted.template
        val format = formats.single { it.id == "wide-skyscraper" }
        val built = assertIs<BuildResult.Built>(buildDocument(template, format, content.heroedBy(strideon), brand.tokens, exampleFonts))
        val slots = checkNotNull(template.layouts[AspectClass.SKYSCRAPER]).stacks.first { stack -> stack.items.any { it.slot == "headline" } }.items.map { it.slot }
        val drawn = built.document.layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot in slots }
        val spread = checkNotNull(built.document.origin).wordsSpread
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon)
        val read = meter.read(template, AspectClass.SKYSCRAPER).single { it.key == "wide-skyscraper/en" }
        val row = format.height / GRID.toDouble()

        assertTrue(spread > 0.0, "positive control: the words of the skyscraper are spread by $spread px")
        assertEquals((drawn.maxOf { it.y + it.height } - drawn.minOf { it.y } - spread) / row, read.rows, 1e-9, "the reading is the stack as it was fitted")
        assertEquals(4, checkNotNull(fit.accepted.plan.layouts.skyscraper.picture).area.h, "the window is the one the relay pinned before the spread")
        assertEquals(TextValign.MIDDLE, fit.accepted.plan.layouts.skyscraper.text.valign)
    }

    private fun plates(accepted: AcceptedPlan, pictures: List<LabeledFacts>) =
        pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, pictures).filter { it.kind == Kind.PLATE }

    /**
     * The portrait of the relayed Veil Lab answer with its window narrowed by [inset] columns on each side and its logo in [corner]: the
     * logo plate lies across the window's edge for some of these (the example brand's logo is narrower than the recorded one's).
     */
    private fun portraitWith(fit: FittedPlan, inset: Int, corner: LogoCorner): AcceptedPlan {
        val layout = fit.accepted.plan.layouts.portrait
        val picture = checkNotNull(layout.picture)
        val narrowed = layout.copy(
            picture = picture.copy(area = picture.area.copy(x = inset, w = GRID - 2 * inset)),
            logo = layout.logo.copy(place = corner)
        )
        val plan = fit.accepted.plan.with(AspectClass.PORTRAIT, narrowed)

        return AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "known-plate")).value)
    }

    @Test
    fun `a logo plate across a window's edge is found, and the studio moves the logo to a corner where it lies wholly on or wholly off`() {
        val fit = fitPlan(worded("veil-gem-2", veilLab), formats, content, brand.tokens, exampleFonts, veilLab)
        val tries = (1..4).flatMap { inset -> LogoCorner.entries.map { inset to it } }
        val found = tries.associateWith { (inset, corner) -> plates(portraitWith(fit, inset, corner), veilLab) }
        val (inset, corner) = assertNotNull(found.entries.firstOrNull { it.value.isNotEmpty() }?.key, "positive control: some plate lies across an edge")
        val across = portraitWith(fit, inset, corner)
        val sentence = plates(across, veilLab).single().sentence

        assertTrue(sentence.startsWith("portrait logo plate ("), sentence)
        assertTrue(found.values.any { it.isEmpty() }, "negative control: other places have the plate wholly on or wholly off, and are no finding")

        val made = assertNotNull(mendPictures(across, formats, content, brand.tokens, exampleFonts, veilLab))
        val moved = made.mends.filter { it.kind == MendKind.LOGO_MOVED }

        assertEquals(listOf(AspectClass.PORTRAIT), moved.map { it.shape }, made.mends.map { it.sentence }.toString())
        assertTrue("has its plate wholly on the picture or wholly off it" in moved.single().sentence, moved.single().sentence)
        assertEquals(emptyList(), plates(made.accepted, veilLab), "the plate lies wholly on or wholly off at every size")
        assertNotEquals(corner, made.accepted.plan.layouts.portrait.logo.place)
        assertEquals(
            across.plan.layouts.portrait.copy(logo = made.accepted.plan.layouts.portrait.logo),
            made.accepted.plan.layouts.portrait,
            "nothing but the corner of the logo moved"
        )
    }

    @Test
    fun `the skyscraper's window is as short as the widest product needs and no shorter`() {
        val fit = fitPlan(worded("strideon-1", strideon), formats, content, brand.tokens, exampleFonts, strideon)
        val rows = checkNotNull(fit.accepted.plan.layouts.skyscraper.picture).area.h

        assertEquals(4, rows)
    }

    @Test
    fun `a plan that shows every product as it is written is not laid again`() {
        val words = worded("strideon-1", calm)
        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, calm)

        assertEquals(emptyList(), cuts(words, calm))
        assertEquals(emptyList(), fit.mends)
    }
}
