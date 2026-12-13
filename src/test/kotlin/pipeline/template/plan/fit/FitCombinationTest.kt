package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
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
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The room the recorded skyscraper's band is read to: 34.1 percent with the words at the foot, 17.9 percent in the middle. */
private const val BAND_TOLERANCE = 0.005

/** The Strideon direction of a Gemini live run as it recorded it: its story follows the square's layout where no rows show the pack. */
private const val ANSWER = "gstrideon-1"

/**
 * The fit of the relays together: the story that follows the square's layout is proven on the square that is saved, the
 * plan rules run on the combination, and a combination that does not hold gives up the story's relay and keeps the square's.
 */
@Tag("slow")
class FitCombinationTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    /** The plan as the words stage returns it for this answer: the story's law has laid the photograph at the foot, where both pictures stand clear of the covered bands. */
    private fun wordedWithStoryLaw(): AcceptedPlan = wordedAnswer(ANSWER, veilLab, "combined", formats, content, brand.tokens)

    /**
     * The same plan with the story as the tall layout derives it: the words stage leaves the story so whenever no window or crop of its own stands the product clear of the covered bands, and
     * only such a story can follow the square's layout, which is what these tests are about. A story the law laid at the foot does not depend on the square and is kept (the last test here).
     */
    private fun worded(): AcceptedPlan {
        val law = wordedWithStoryLaw()
        val plan = law.plan.copy(storyRows = null, storyAtFoot = false, storyCrop = null, storyLogoScale = null)

        return AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, law.template.id)).value)
    }

    private fun relay(words: AcceptedPlan, shape: AspectClass) =
        assertNotNull(relaidPackWindow(words, shape, formats, content, brand.tokens, exampleFonts, veilLab), "$shape is relaid")

    /** The old order of [fitPlan]: each relay laid on the plan as written, the tall's first, so that the square's own replaces the square the story was proven on. */
    private fun oldOrder(words: AcceptedPlan, relays: Map<AspectClass, RelaidWindow>) = relays.entries.fold(words.plan) { plan, (shape, window) ->
        val laid = window.others.entries.fold(plan.withLayout(shape, window.layout)) { each, (other, layout) -> each.withLayout(other, layout) }

        window.storyRows?.let { laid.copy(storyRows = it) } ?: laid
    }

    @Test
    fun `the story that follows the square is proven on the square that is saved, and the plan rules hold on the combination`() {
        val words = worded()
        val story = relay(words, AspectClass.TALL)
        val square = relay(words, AspectClass.SQUARE)
        assertEquals(setOf(AspectClass.SQUARE), story.others.keys, "positive control: the story follows the square's layout")
        assertEquals(0, story.storyRows)

        val relays = mapOf(AspectClass.TALL to story, AspectClass.SQUARE to square)
        val old = oldOrder(words, relays)
        assertNotEquals(story.others.getValue(AspectClass.SQUARE), old.layouts.square, "the old order saved a square the story was not proven on")
        assertEquals(square.layout, old.layouts.square, "the old order saved the square's own relay")

        val fit = combinedFit(words, emptyMap(), relays, formats, content, brand.tokens, exampleFonts, veilLab)
        val saved = fit.accepted.plan
        val proven = assertNotNull(unbornStory(AcceptedPlan(saved, fit.accepted.template), formats, content, brand.tokens, exampleFonts, veilLab))

        assertEquals(0, saved.storyRows, "the story follows the square")
        assertEquals(emptyList(), checkPlan(saved), "the plan rules hold on the combined plan")
        assertEquals(saved.layouts.square, proven.others.getValue(AspectClass.SQUARE), "the square the story was proven on is the square that is saved")
        assertEquals(saved.layouts.tall, proven.layout, "and the story is the one that is saved")
        assertEquals(setOf(AspectClass.SQUARE, AspectClass.TALL), fit.mends.mapNotNull { it.shape }.toSet(), "both are told")
    }

    @Test
    fun `a story that does not hold on the square that is saved is given up and the square's relay is kept`() {
        val words = worded()
        val story = relay(words, AspectClass.TALL)
        val square = relay(words, AspectClass.SQUARE)
        val picture = checkNotNull(square.layout.picture)
        val narrow = (1..3).map { w -> square.layout.copy(picture = picture.copy(area = picture.area.copy(x = GRID - w, w = w))) }
            .map { RelaidWindow(it, square.choice, square.mend) }
            .firstOrNull { each ->
                val plan = words.plan.withRelays(mapOf(AspectClass.SQUARE to each))
                val compiled = compilePlan(plan, words.template.id) as? PlanResult.Ok<Template>

                checkPlan(plan).isEmpty() && compiled != null &&
                    unbornStory(AcceptedPlan(plan, compiled.value), formats, content, brand.tokens, exampleFonts, veilLab) == null
            }
        val kept = assertNotNull(narrow, "positive control: some window of the square leaves no story that follows it")

        val fit = combinedFit(words, emptyMap(), mapOf(AspectClass.TALL to story, AspectClass.SQUARE to kept), formats, content, brand.tokens, exampleFonts, veilLab)

        assertEquals(emptyList(), checkPlan(fit.accepted.plan))
        assertEquals(kept.layout, fit.accepted.plan.layouts.square, "the square's relay is kept")
        assertEquals(words.plan.layouts.tall, fit.accepted.plan.layouts.tall, "the story is as it was")
        assertEquals(listOf(kept.mend), fit.mends)
    }

    @Test
    fun `a story the law laid at the foot is not relaid, and the square's relay is laid beside it without changing it`() {
        val law = wordedWithStoryLaw()
        val square = relay(law, AspectClass.SQUARE)

        assertTrue(law.plan.storyAtFoot, "positive control: the words stage laid the story at the foot")
        assertEquals(null, relaidPackWindow(law, AspectClass.TALL, formats, content, brand.tokens, exampleFonts, veilLab), "no relay is laid anew on a story the law placed")

        val fit = combinedFit(law, emptyMap(), mapOf(AspectClass.SQUARE to square), formats, content, brand.tokens, exampleFonts, veilLab)
        val saved = fit.accepted.plan

        assertEquals(square.layout, saved.layouts.square, "the square's relay is laid")
        assertEquals(listOf(law.plan.storyRows, law.plan.storyAtFoot, law.plan.storyCrop), listOf(saved.storyRows, saved.storyAtFoot, saved.storyCrop), "the story the law placed is as it was")
        assertEquals(law.plan.layouts.tall, saved.layouts.tall)
    }

    @Test
    fun `a combination the plan rules refuse in every part returns the plan as it was, with no mend`() {
        val words = worded()
        val square = relay(words, AspectClass.SQUARE)
        val broken = RelaidWindow(square.layout.copy(text = square.layout.text.copy(area = Area(1, 0, 10, 1))), square.choice, square.mend)

        assertTrue(checkPlan(words.plan.withRelays(mapOf(AspectClass.SQUARE to broken))).isNotEmpty(), "positive control: the square laid so breaks the plan rules")

        val none = combinedFit(words, emptyMap(), mapOf(AspectClass.SQUARE to broken), formats, content, brand.tokens, exampleFonts, veilLab)

        assertEquals(words.plan, none.accepted.plan, "with no relay that holds the plan is as it was")
        assertEquals(emptyList(), none.mends)
    }

    @Test
    fun `a plan that breaks a plan rule of its own still has its zoom and focus fitted, and the relays that cannot pass the rules are dropped`() {
        val words = worded()
        val square = relay(words, AspectClass.SQUARE)
        val tall = words.plan.layouts.tall
        val faulty = words.plan.withLayout(AspectClass.TALL, tall.copy(text = tall.text.copy(area = tall.text.area.copy(w = GRID - 2, h = 1))))
        val own = AcceptedPlan(faulty, assertIs<PlanResult.Ok<Template>>(compilePlan(faulty, words.template.id)).value)
        val picture = checkNotNull(faulty.layouts.tall.picture)
        val raised = picture.copy(zoom = picture.zoom + 5)

        assertTrue(checkPlan(faulty).isNotEmpty(), "positive control: the plan breaks a plan rule before the fit")
        assertNotEquals(square.layout, faulty.layouts.square, "positive control: the square's relay would change the square")

        val fit = combinedFit(own, mapOf(AspectClass.TALL to raised), emptyMap(), formats, content, brand.tokens, exampleFonts, veilLab)

        assertEquals(raised, fit.accepted.plan.layouts.tall.picture, "the zoom is fitted")
        assertEquals(listOf(AspectClass.TALL), fit.shapes)
        assertEquals(emptyList(), fit.mends)

        val withRelay = combinedFit(own, mapOf(AspectClass.TALL to raised), mapOf(AspectClass.SQUARE to square), formats, content, brand.tokens, exampleFonts, veilLab)

        assertEquals(raised, withRelay.accepted.plan.layouts.tall.picture, "a relay that the rules refuse does not stop the zoom")
        assertEquals(faulty.layouts.square, withRelay.accepted.plan.layouts.square, "and is not laid")
        assertEquals(emptyList(), withRelay.mends)
    }

    @Test
    fun `the refit of the words always has a window to take, whatever the reaches are`() {
        val words = worded()
        val square = relay(words, AspectClass.SQUARE)
        val window = RelaidWindow(square.layout, square.choice, square.mend)
        val sizes = listOf(40, 90, 60)

        for (reaches in listOf(listOf(0.2, 0.3, 0.1), listOf(Double.NaN, Double.NaN, Double.NaN), listOf(Double.MAX_VALUE, 0.0, Double.POSITIVE_INFINITY))) {
            val laid = reaches.zip(sizes).map { (reach, size) -> Laid(window, reach, size) }

            assertTrue(fullest(laid) in laid, "reaches $reaches")
        }

        assertEquals(90, fullest(listOf(0.9, 0.95, 0.5).zip(sizes).map { (reach, size) -> Laid(window, reach, size) }).size, "of the windows that reach, the largest")
    }

    @Test
    fun `a window of one column says one column, and of several says columns`() {
        assertTrue("window 1 column wide so that" in windowSentence(AspectClass.STRIP, 1, "column", "pack"), windowSentence(AspectClass.STRIP, 1, "column", "pack"))
        assertTrue("window 2 columns wide so that" in windowSentence(AspectClass.STRIP, 2, "column", "pack"))
        assertTrue("window 1 row deep so that" in windowSentence(AspectClass.SKYSCRAPER, 1, "row", "pack"))
        assertTrue("window 4 rows deep so that" in windowSentence(AspectClass.SKYSCRAPER, 4, "row", "pack"))
    }
}
