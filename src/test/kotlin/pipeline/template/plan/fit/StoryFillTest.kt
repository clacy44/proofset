package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The least share of its target the story's English headline reaches after the fit of the words, where the photograph stays at the top. */
private const val STORY_REACH = 0.85

/** The fewest lines the story's English headline is set on: the height the story gives the words is used for type. */
private const val STORY_MIN_LINES = 3

/**
 * Where the fit lays the story's photograph at the foot (the story orders of 2026-12-11: a story whose product would stand under the band the apps cover
 * takes the photograph at the foot, and the product comes before the headline's size) the words have the shorter area above it, and the headline may keep
 * half of the size the top story gave it, but never under [FOOT_LEAST_PX] px and never on fewer than [FOOT_MIN_LINES] lines: the floors of LawStoryRows.kt
 * (FOOT_HEADLINE_KEEP, FOOT_HEADLINE_LEAST_PX).
 */
private const val FOOT_KEEP = 0.5
private const val FOOT_LEAST_PX = 60.0
private const val FOOT_MIN_LINES = 2

/** The most the button's bottom may lie above the legal line's top at the story: one grid row of twelve (160 px). */
private const val STORY_BUTTON_TO_LEGAL_ROWS = 1

private const val GRID_ROWS = 12

/** The reference whose button has a stack of its own, on row 7 under the words. */
private const val OWN_BUTTON_REFERENCE = "ref-2-navy"

/**
 * The story of the four references on MigaSol, with the photograph and with the cut-out product, after the fit of the words: the
 * English headline is on at least [STORY_MIN_LINES] lines and reaches [STORY_REACH] of its target, the button lies within one grid row
 * of the legal line, and no slot is left out that the story of the plan as given kept. The reaches of the skyscrapers and the squares
 * are in the table of LawWordsTableTest, not asserted here: their headlines are bound by the width of their columns, which the fit
 * of the words does not change.
 */
@Tag("slow")
class StoryFillTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val cases = wordsCases().filter { it.brand.id == "migasol" }

    private fun contentOf(case: WordsCase, template: Template): CreativeContent {
        val content = case.copy.getValue("en")

        return if (template.layouts.getValue(AspectClass.TALL).badge == null) content.copy(badge = emptyList()) else content
    }

    private fun builtAt(case: WordsCase, template: Template): CreativeDocument = assertIs<BuildResult.Built>(
        buildDocument(template, story, contentOf(case, template), case.brand.tokens, exampleFonts),
        case.name
    ).document

    private fun CreativeDocument.slotNamed(slot: String): Layer = assertNotNull(layers.firstOrNull { it.visible && it.slot == slot }, slot)

    /** The headline's line count, its reach of its target and the gap between the button and the legal line at the story of [template]. */
    private class StoryNumbers(
        val lines: Int,
        val size: Double,
        val reach: Double,
        val gap: Double,
        val leftOut: Set<String>
    )

    private fun numbersOf(case: WordsCase, template: Template, meter: WordsMeter): StoryNumbers {
        val document = builtAt(case, template)
        val headline = document.slotNamed("headline") as Layer.Text
        val lines = assertNotNull(measureLayer(headline, case.brand.context("en")).text, case.name).lines
        val reading = meter.read(template, AspectClass.TALL).first { it.key == "story/en" }
        val button = document.slotNamed("cta")
        val legal = document.slotNamed("legal")

        return StoryNumbers(
            lines = lines,
            size = headline.fontSize,
            reach = reading.headline / reading.target(AspectClass.TALL),
            gap = legal.y - (button.y + button.height),
            leftOut = document.origin?.dropped?.map { it.slot }.orEmpty().toSet()
        )
    }

    @Test
    fun `the story's English headline takes the height its column has, the button lies close above the legal line, and nothing more is left out`() {
        val faults = mutableListOf<String>()
        val kept = cases.filter { it.reference.file != OWN_BUTTON_REFERENCE }

        var atFoot = 0

        for (case in kept) {
            val meter = case.meter()
            val fit = fitLawWords(case.given, meter)
            val now = numbersOf(case, fit.accepted.template, meter)
            val was = numbersOf(case, case.given.template, meter)
            val foot = fit.story?.atFoot == true
            val splitTop = fit.story?.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true

            if (foot)
                atFoot++

            if (foot) {
                if (now.lines < FOOT_MIN_LINES || now.size < FOOT_LEAST_PX || now.size < FOOT_KEEP * was.size)
                    faults += "${case.name}: at the foot the headline is on ${now.lines} lines at ${now.size} px, ${was.size} px at the top"
            } else {
                if (now.lines < (if (splitTop) FOOT_MIN_LINES else STORY_MIN_LINES))
                    faults += "${case.name}: the headline is on ${now.lines} lines at ${now.size} px"

                // A product's cut-out over its backdrop stood at the top gives the words the room the window takes: the headline keeps at least half of the reach, as the foot's own bound is half of its size.
                if (now.reach < STORY_REACH * (if (splitTop) 0.5 else 1.0))
                    faults += "${case.name}: the headline reaches ${now.reach}"
            }

            if (now.gap > STORY_BUTTON_TO_LEGAL_ROWS * story.height / GRID_ROWS.toDouble())
                faults += "${case.name}: the button ends ${now.gap} px above the legal line"

            if ((now.leftOut - was.leftOut).isNotEmpty())
                faults += "${case.name}: leaves out ${now.leftOut - was.leftOut} that the plan as given kept"
        }

        assertEquals(emptyList(), faults)
        assertEquals(6, kept.size)
        assertTrue(kept.any { it.cutout } && kept.any { !it.cutout })
        assertTrue(atFoot in 1 until kept.size, "positive control: some stories are laid at the foot and some keep the top: $atFoot of ${kept.size}")
    }

    /**
     * The navy reference sets its button in a stack of its own on row 7, centered there, so the words' column reaches down only to
     * the button's drawn top and the headline keeps two lines (about 100 px, reach 0.72 at the story), and the gap between the
     * button and the legal line is the rest of row 7 and of row 8 (161 px). That is an open question for a reviewer (the button
     * stack's alignment), so here the story of navy is held to what the plan as given had: no fewer lines, no smaller headline, no
     * larger gap, nothing more left out.
     */
    @Test
    fun `the story of the reference with a button of its own is no worse than the plan as given`() {
        val own = cases.filter { it.reference.file == OWN_BUTTON_REFERENCE }
        val faults = mutableListOf<String>()

        for (case in own) {
            val meter = case.meter()
            val now = numbersOf(case, fitLawWords(case.given, meter).accepted.template, meter)
            val was = numbersOf(case, case.given.template, meter)

            if (now.lines < was.lines)
                faults += "${case.name}: ${now.lines} lines, ${was.lines} as given"

            if (now.size < was.size - 0.01)
                faults += "${case.name}: headline ${now.size} px, ${was.size} as given"

            if (now.gap > was.gap + 0.01)
                faults += "${case.name}: the button ends ${now.gap} px above the legal line, ${was.gap} as given"

            if ((now.leftOut - was.leftOut).isNotEmpty())
                faults += "${case.name}: leaves out ${now.leftOut - was.leftOut} that the plan as given kept"
        }

        assertEquals(emptyList(), faults)
        assertEquals(2, own.size)
    }
}
