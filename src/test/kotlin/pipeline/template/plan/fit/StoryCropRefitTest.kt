package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fit of the tall class reads a story that has a crop of its own (the story's law chose it, and the product stands whole and clear of
 * the bands the apps cover) with that crop, as it is drawn, and not with the tall layout's pair: the story the law proved keeps the
 * pair and is laid nothing anew, so the mends that follow (the button's color, a window) leave it, and a story whose product is cut even
 * with its crop has no pair and is laid again as before. The design is the one a live run refused first and the studio then mended:
 * Strideon's framed print, on its two located scenes.
 */
class StoryCropRefitTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val formats = builtInFormats()
    private val content = brand.content(brand.productIds.first(), "de-DE")

    private val words: AcceptedPlan = run {
        val answer = directedAnswerOf("/known-products/strideon-3.json")
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE, located = true)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "crop-refit")).value
        val meter = lawWordsMeter(formats, mapOf("de-DE" to content), brand.tokens, exampleFonts, strideon)

        fitLawWords(AcceptedPlan(corrected, first), meter).accepted
    }

    @Test
    fun `the mends of a plan that the fit has fitted keep the story's crop, and the tall button is mended with it`() {
        val fitted = fitPlan(words, formats, content, brand.tokens, exampleFonts, strideon).accepted
        assertNotNull(fitted.plan.storyCrop, "positive control: the story has a crop of its own when the mends begin")
        assertNotNull(fitted.template.story, "positive control: the story is the plan's own when the mends begin")

        val made = assertNotNull(mendPictures(fitted, formats, content, brand.tokens, exampleFonts, strideon))

        assertTrue(made.mends.any { it.shape == AspectClass.TALL && it.kind == MendKind.BUTTON_COLOR }, "the tall button is mended: ${made.mends}")
        assertEquals(fitted.plan.storyCrop, made.accepted.plan.storyCrop)
        assertNotNull(made.accepted.template.story, "the story is still the plan's own and does not follow the square")
    }

    /** The pair that the scene fit takes for the tall class of [story], with the story read as it is drawn, or null where no pair keeps the product whole. */
    private fun pairFor(story: AcceptedPlan): FocusZoom? {
        val picture = checkNotNull(story.plan.layouts.tall.picture)
        val sizes = formats.filter { layoutClassOf(story.template, it) == AspectClass.TALL }
        val windows = heroWindowsOf(story.template, AspectClass.TALL, sizes, content, brand.tokens, exampleFonts, strideon) { storyCropAt(story, AspectClass.TALL, it) }

        return sceneFit(windows, strideon, FocusZoom(picture.focus, picture.zoom))
    }

    @Test
    fun `the story is read with its crop of its own, so the story the law proved keeps the pair the tall layout has`() {
        val picture = checkNotNull(words.plan.layouts.tall.picture)

        assertEquals(FocusZoom(picture.focus, picture.zoom), pairFor(words))
    }

    @Test
    fun `a story whose product is cut even with its crop of its own has no pair, so it is still laid again`() {
        val cropped = words.plan.copy(storyCrop = StoryCrop(PictureFocus.LEFT, 200))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(cropped, "crop-cut")).value
        val meter = lawWordsMeter(formats, mapOf("de-DE" to content), brand.tokens, exampleFonts, strideon)
        val story = AcceptedPlan(cropped, template)

        assertNotNull(story.template.story, "positive control: the plan has a story of its own with that crop")
        assertTrue(meter.read(story.template, AspectClass.TALL).filter { it.story && !it.isLimit }.any { it.cut > PRODUCT_TOLERANCE }, "positive control: the product is cut with that crop")

        assertNull(pairFor(story))
    }
}
