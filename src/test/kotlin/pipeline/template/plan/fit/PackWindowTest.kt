package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawLayoutAt
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The family each reference builds on: the family of the system plan that reproduces it. */
private fun familyOf(reference: ReferenceDirection): PlanType = when (reference.file) {
    "ref-4-curve" -> PlanType.ORBIT
    "ref-2-navy" -> PlanType.FULLBLEED
    else -> PlanType.DIAGONAL
}

@Tag("slow")
class PackWindowTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val formats = builtInFormats()
    private val content = brand.content(product, "en").copy(heroSubject = facts.heroSubject())
    private val pictures = listOf(LabeledFacts("product 1", "hero/" + product.id, facts))
    private val copy = exampleLocales.associateWith { brand.content(product, it).copy(heroSubject = facts.heroSubject()) }

    /** The plan of [reference] in the pack-shot kind as the judging takes it to the picture rules: mended, words fitted, windows fitted. */
    private fun fitted(reference: ReferenceDirection, shortened: Map<AspectClass, Int> = emptyMap(), storyRows: Int? = null): AcceptedPlan =
        fitPlanOf(reference, shortened, storyRows).accepted

    private fun fitPlanOf(reference: ReferenceDirection, shortened: Map<AspectClass, Int> = emptyMap(), storyRows: Int? = null): FittedPlan =
        fitPlan(wordsOf(reference, shortened, storyRows), formats, content, brand.tokens, exampleFonts, pictures)

    /** The plan after the fit of the words, which is what the fit of the pictures is given; [storyRows] is set after it, as the words' stage would not keep it. */
    private fun wordsOf(reference: ReferenceDirection, shortened: Map<AspectClass, Int>, storyRows: Int?): AcceptedPlan {
        val answer = reference.answer
        val campaign = DirectionCampaign(answer.name, answer.idea, familyOf(reference), facts.kind)
        val resolved = resolveSystem(answer.direction, mutableListOf()).forPicture(PictureKind.PACK_SHOT)
        var plan = mendPlan(expandDirection(answer.direction, campaign).plan).plan

        for ((shape, cells) in shortened)
            plan = plan.withLayout(shape, lawLayoutAt(shape, resolved, cells))

        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "pack-window-${reference.file}")).value
        val meter = lawWordsMeter(formats, copy, brand.tokens, exampleFonts, pictures)
        val words = fitLawWords(AcceptedPlan(plan, first), meter).accepted

        if (storyRows == null)
            return words

        val named = words.plan.copy(storyRows = storyRows)

        return AcceptedPlan(named, assertIs<PlanResult.Ok<Template>>(compilePlan(named, "pack-window-story-${reference.file}")).value)
    }

    private fun cuts(accepted: AcceptedPlan): List<AspectClass> =
        pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, pictures)
            .filter { it.kind == Kind.CUT }
            .map { it.shape }

    @Test
    fun `a pack shot is cut only where no window of the plan's grammar shows it whole`() {
        val cut = referenceDirections.associate { it.file to cuts(fitted(it)) }

        assertEquals(
            emptyMap<String, List<AspectClass>>(),
            cut.filterValues { it.isNotEmpty() }
        )
    }

    @Test
    fun `a window too short for the pack is laid again taller`() {
        val red = referenceDirections.first { it.file == "ref-5-red" }
        val accepted = fitted(red, mapOf(AspectClass.PORTRAIT to 3))
        val window = accepted.plan.layouts.portrait.picture?.area

        assertNotNull(window)
        assertTrue(window.h > 3, "the portrait window has ${window.h} rows")
        assertEquals(emptyList(), cuts(accepted).filter { it == AspectClass.PORTRAIT })
    }

    @Test
    fun `a window the button's own row leaves no rows for is laid taller with the button in the column`() {
        val navy = referenceDirections.first { it.file == "ref-2-navy" }
        val accepted = fitted(navy)
        val layout = accepted.plan.layouts.portrait
        val window = layout.picture?.area

        assertNotNull(window)
        assertEquals(GRID, window.w)
        assertTrue(window.h > 6, "the portrait window has ${window.h} rows")
        assertEquals(null, layout.button.area)
        assertEquals(emptyList(), cuts(accepted).filter { it == AspectClass.PORTRAIT })
    }

    @Test
    fun `the strip's window may be one column wide, or two where the product is whole in them, and the strip still reads picture, words, button, logo`() {
        for (reference in referenceDirections) {
            val strip = checkNotNull(fitted(reference).plan.layouts.strip)
            val picture = checkNotNull(strip.picture).area
            val button = checkNotNull(strip.button.area)
            val words = strip.text.area
            val logoColumns = 2

            // The navy reference keeps the two columns the laws write: the strip's crop is set from the pack's box, which stands it whole there, so no one-column window is laid.
            assertEquals(if (reference.file == "ref-2-navy") 2 else 1, picture.w, reference.file)

            if (picture.x == 0)
                assertTrue(picture.x + picture.w <= words.x && words.x + words.w <= button.x && button.x + button.w <= GRID - logoColumns, reference.file)
            else
                assertTrue(logoColumns <= words.x && words.x + words.w <= button.x && button.x + button.w <= picture.x, reference.file)
        }
    }

    @Test
    fun `the fit tells a window it laid anew as a mend`() {
        val red = referenceDirections.first { it.file == "ref-5-red" }
        val fit = fitPlanOf(red, mapOf(AspectClass.PORTRAIT to 3))

        val portrait = fit.mends.filter { it.shape == AspectClass.PORTRAIT }

        assertEquals(1, portrait.size)
        assertTrue(portrait.single().sentence.contains("so that the whole pack shows"))
    }

    @Test
    fun `the button that joins the words' column is told in the mend`() {
        val navy = referenceDirections.first { it.file == "ref-2-navy" }
        val portrait = fitPlanOf(navy).mends.single { it.shape == AspectClass.PORTRAIT }

        assertTrue(portrait.sentence.contains("the button joins the words' column"), portrait.sentence)
    }

    @Test
    fun `a story with too few rows for the pack is given the nearest count that shows it whole`() {
        val red = referenceDirections.first { it.file == "ref-5-red" }
        val shortStory = wordsOf(red, emptyMap(), 2)
        val fit = fitPlan(shortStory, formats, content, brand.tokens, exampleFonts, pictures)
        val rows = checkNotNull(fit.accepted.plan.storyRows)
        val mend = fit.mends.single { it.shape == AspectClass.TALL }

        assertTrue(rows > 2, "the story has $rows rows")
        assertTrue(mend.sentence.startsWith("The story gives the photograph $rows rows so that the whole pack shows"), mend.sentence)
        assertEquals(emptyList(), cuts(fit.accepted).filter { it == AspectClass.TALL })
    }

    @Test
    fun `where the button's own row refuses the rows the button joins the words' column at the tall class and the story has the rows`() {
        val navy = referenceDirections.first { it.file == "ref-2-navy" }
        val fit = fitPlanOf(navy)
        val tall = fit.accepted.plan.layouts.tall
        val mend = fit.mends.single { it.shape == AspectClass.TALL }

        assertEquals(5, fit.accepted.plan.storyRows)
        assertEquals(null, tall.button.area)
        assertTrue(mend.sentence.contains("and the button joins the words' column"), mend.sentence)
        assertEquals(emptyList(), cuts(fit.accepted).filter { it == AspectClass.TALL })
    }

    @Test
    fun `the story that follows the square's layout in its own frame is taken only where the pack is whole there`() {
        val navy = referenceDirections.first { it.file == "ref-2-navy" }
        val words = wordsOf(navy, emptyMap(), null)
        val window = unbornStory(words, formats, content, brand.tokens, exampleFonts, pictures)

        assertNotNull(window)
        assertEquals(0, window.storyRows)
        assertTrue(window.mend.sentence.contains("follows the square's layout in its own frame"), window.mend.sentence)

        val plan = words.plan.withLayout(AspectClass.TALL, window.layout).let { laid -> window.others.entries.fold(laid) { each, (shape, layout) -> each.withLayout(shape, layout) } }.copy(storyRows = 0)
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "pack-window-unborn")).value

        assertEquals(null, template.story)
        assertEquals(emptyList(), cuts(AcceptedPlan(plan, template)).filter { it == AspectClass.TALL || it == AspectClass.SQUARE })
    }
}
