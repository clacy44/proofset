package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.STORY_SIZE_ADVICE
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The direction that closed a live design the studio refused: a full tinted photograph, small type, the button in the column. */
private const val FULL_TINT_SMALL =
    """{"name":"Cream Tint","idea":"Full cream-tinted photograph with accent corner dots and an accent first line.","direction":{"arrangement":"full","photo":{"end":"end","upright":"bottom","share":"generous","tone":"tinted"},"riders":[{"kind":"dots","side":"corner","color":"accent","at":0,"length":20,"opacity":80}],"ground":"surface","type":{"set":"poster","accent":"firstLine","size":"small"},"button":{"place":"column"},"logo":{"size":"large"}}}"""

/** A full tinted photograph with kicker type set large and the button a pill with an arrow: the headline there is long, and no row count keeps every line. */
private const val FULL_TINT_LARGE =
    """{"name":"Teal Tint","idea":"Full tinted photograph in deep teal with corner dots and an accent last line.","direction":{"arrangement":"full","photo":{"end":"end","upright":"bottom","tone":"tinted"},"riders":[{"kind":"dots","side":"corner","color":"accent","at":15,"length":45}],"ground":"primary","type":{"set":"kicker","accent":"lastLine","size":"large"},"button":{"place":"column","shape":"pill","icon":"arrow","color":"accent"},"logo":{"size":"large"},"badge":null}}"""

/**
 * The story of a product's cut-out over a full photograph: the window across the top is the whole of what the story has for the photograph, and the product stands in the
 * clear part of it. Where the rows the words leave it put that window wholly under the band the apps cover at the head, the product is drawn under the size it needs, and
 * no word of a direction changes that: the rows are the studio's to set.
 */
class StoryCutoutRowsTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val bandBottom = checkNotNull(story.safeArea).top
    private val bandTop = story.height - checkNotNull(story.safeArea).bottom
    private val brand = exampleBrands.first { it.id == "larkwell" }
    private val example = splitExamples.first { it.brand === brand }
    private val copy: Map<String, CreativeContent> = wordsLocales.associateWith { example.content(it) }
    private val pictures = cutoutPictures(copy.getValue("en"))
    private val meter = lawWordsMeter(builtInFormats(), copy, brand.tokens, exampleFonts, pictures)

    private fun given(text: String): AcceptedPlan {
        val answer = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text)).value
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.PRODUCT)
        val plan = mendPlan(expandDirection(answer.direction, campaign).plan).plan

        return AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "cutout-rows")).value)
    }

    private fun builtAt(template: Template): CreativeDocument {
        val content = copy.getValue("en")
        val fitted = if (template.layouts.getValue(AspectClass.TALL).badge == null) content.copy(badge = emptyList()) else content

        return assertIs<BuildResult.Built>(buildDocument(template, story, fitted, brand.tokens, exampleFonts)).document
    }

    private fun productAt(template: Template): HeroMeasure {
        val window = assertNotNull(heroWindowOf(builtAt(template), AspectClass.TALL, "story", layoutArtboardOf(template, story)))

        return heroMeasures(window, pictures).first()
    }

    private fun storyReadings(template: Template): List<WordsReading> =
        meter.read(template, AspectClass.TALL).filter { it.story && !it.isLimit }

    @Test
    fun `a product's cut-out over a full photograph stands whole below the band at the size it needs, at the rows that allow it`() {
        val accepted = given(FULL_TINT_SMALL)
        val fit = fitLawWords(accepted, meter)
        val line = assertNotNull(fit.story)
        val measure = productAt(fit.accepted.template)
        val bottom = measure.drawn.y + measure.drawn.height
        val where = "rows ${line.chosen}, product ${(measure.size * 1000).toInt() / 10.0} percent, y ${measure.drawn.y} to $bottom"

        assertEquals(5, line.chosen, where)
        assertTrue(assertNotNull(line.footNote, where).contains("; the headline is set at "), where)
        assertTrue(measure.size >= sizeFloor(AspectClass.TALL), where)
        assertTrue(measure.drawn.y >= bandBottom, where)
        assertTrue(bottom <= bandTop, where)

        val kept = storyReadings(accepted.template)

        for (reading in storyReadings(fit.accepted.template)) {
            val was = kept.first { it.key == reading.key }

            assertEquals(emptySet(), reading.leftOut - was.leftOut, "${reading.key}: $where")
        }
    }

    @Test
    fun `a story whose every larger window loses a line keeps the two rows the copy leaves it, with its old sentence`() {
        val fit = fitLawWords(given(FULL_TINT_LARGE), meter)
        val line = assertNotNull(fit.story)

        assertEquals(1, line.given)
        assertEquals(2, line.chosen)
        assertTrue(fit.mends.any { it.sentence == "The story gives the photograph 2 rows, not 1, so that the window follows the copy." })
        assertTrue(fit.mends.none { it.sentence.startsWith(STORY_PRODUCT_ROWS_NOTE) })
    }

    @Test
    fun `a story's size sentence for a cut-out over a full photograph names what the direction can change, and every other window keeps its own`() {
        val template = fitLawWords(given(FULL_TINT_LARGE), meter).accepted.template
        val measured = measurePictureRules(template, builtInFormats(), copy.getValue("en"), brand.tokens, exampleFonts, pictures)
        val storyHeroes = measured.heroes.filter { it.where.startsWith(story.name) }
        val told = storyHeroes.flatMap { heroFindings(it) }.map { it.sentence }
        val needs = "it needs at least 20%; "

        assertTrue(storyHeroes.isNotEmpty() && storyHeroes.all { it.rowsSet })
        assertTrue(told.isNotEmpty() && told.all { it.endsWith(needs + STORY_SIZE_ADVICE) }, told.toString())
        assertTrue(told.none { "make the window larger" in it }, told.toString())
        assertTrue(measured.heroes.filter { it !in storyHeroes }.none { it.rowsSet })

        // The same document measured as an ordinary tall window keeps the sentence it always had.
        val document = builtAt(template)
        val window = assertNotNull(heroWindowOf(document, AspectClass.TALL, "story", layoutArtboardOf(template, story)))
        val ordinary = heroMeasures(window, pictures).flatMap { heroFindings(it) }.map { it.sentence }

        assertTrue(ordinary.isNotEmpty() && ordinary.all { it.endsWith(needs + "make the window larger") }, ordinary.toString())
        assertFalse(ordinary.any { STORY_SIZE_ADVICE in it })
    }

    @Test
    fun `the product's size the meter reads equals the size the picture rules measure at the rows chosen`() {
        val fit = fitLawWords(given(FULL_TINT_SMALL), meter)
        val measure = productAt(fit.accepted.template)
        val reading = storyReadings(fit.accepted.template).first { it.key == "story/en" }

        assertTrue(abs(reading.size - measure.size) < 1e-6, "meter ${reading.size}, rules ${measure.size}")
    }
}
