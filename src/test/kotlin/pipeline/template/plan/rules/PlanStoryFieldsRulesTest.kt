package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.STORY_LOGO_SCALE
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchors
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The rules for the three fields the story merge added to a stored plan, which the studio sets and never asks of a model: the story's logo scale
 * (LayoutPlan.storyLogoScale, from [MIN_STORY_LOGO_SCALE] to [MAX_STORY_LOGO_SCALE]) and the two anchor fractions of the story's crop (StoryCrop.anchorX and
 * anchorY, each from [MIN_STORY_ANCHOR] to [MAX_STORY_ANCHOR], given together or not at all). The clearing of the full photographs added a third studio field, a class's picture anchor
 * (LayoutPlan.pictureAnchors, an x and a y each from [MIN_PICTURE_ANCHOR] to [MAX_PICTURE_ANCHOR]; the type holds the two together, so neither can be given alone).
 */
class PlanStoryFieldsRulesTest {
    private val plan: LayoutPlan = basePlan
    private val scaleRange = "use $MIN_STORY_LOGO_SCALE to $MAX_STORY_LOGO_SCALE"
    private val anchorRange = "use $MIN_STORY_ANCHOR to $MAX_STORY_ANCHOR"
    private val together = "storyCrop: give anchorX and anchorY together, or neither"

    private fun scaled(scale: Double?): List<String> = checkPlan(plan.copy(storyLogoScale = scale))

    private fun cropped(x: Double?, y: Double?): StoryCrop = StoryCrop(PictureFocus.BOTTOM, 120, x, y)

    private fun anchored(x: Double?, y: Double?): List<String> = checkPlan(plan.copy(storyCrop = cropped(x, y)))

    @Test
    fun `the story law sets a logo scale that the rule allows, and the range is the one the rule states`() {
        assertTrue(STORY_LOGO_SCALE in MIN_STORY_LOGO_SCALE..MAX_STORY_LOGO_SCALE, "the law sets $STORY_LOGO_SCALE")
        assertEquals(emptyList(), scaled(STORY_LOGO_SCALE))
        assertEquals(0.5, MIN_STORY_LOGO_SCALE)
        assertEquals(1.0, MAX_STORY_LOGO_SCALE)
    }

    @Test
    fun `a logo scale that is absent, at either end of its range or inside it passes, and any other is refused with its own sentence`() {
        for (scale in listOf(null, MIN_STORY_LOGO_SCALE, 0.8, MAX_STORY_LOGO_SCALE))
            assertEquals(emptyList(), scaled(scale), "scale $scale")

        for (scale in listOf(0.0, -0.8, 0.49, 1.01, 5.0, Double.NaN, Double.POSITIVE_INFINITY))
            assertEquals(listOf("storyLogoScale: $scale is not allowed; $scaleRange"), scaled(scale), "scale $scale")
    }

    @Test
    fun `an anchor that is absent, at either end of its range or inside it passes, and any other is refused with a sentence for its axis`() {
        assertEquals(emptyList(), checkPlan(plan.copy(storyCrop = StoryCrop(PictureFocus.BOTTOM, 120))))

        for (anchor in listOf(MIN_STORY_ANCHOR, 0.4, MAX_STORY_ANCHOR))
            assertEquals(emptyList(), anchored(anchor, 1 - anchor), "anchor $anchor")

        for (anchor in listOf(-0.1, 1.5, 7.0, Double.NaN)) {
            assertEquals(listOf("storyCrop anchorX: $anchor is not allowed; $anchorRange"), anchored(anchor, 0.5), "x $anchor")
            assertEquals(listOf("storyCrop anchorY: $anchor is not allowed; $anchorRange"), anchored(0.5, anchor), "y $anchor")
        }

        assertEquals(
            listOf("storyCrop anchorX: 7.0 is not allowed; $anchorRange", "storyCrop anchorY: -1.0 is not allowed; $anchorRange"),
            anchored(7.0, -1.0)
        )
    }

    @Test
    fun `the two anchors are given together or not at all`() {
        assertEquals(listOf(together), anchored(0.4, null))
        assertEquals(listOf(together), anchored(null, 0.4))
        assertEquals(listOf("storyCrop anchorX: 7.0 is not allowed; $anchorRange", together), anchored(7.0, null))
    }

    @Test
    fun `a stored plan with a logo scale of 5 or an anchor of 7 is refused by the gate with the rule sentence, and one with the law scale is accepted`() {
        fun gate(changed: LayoutPlan): PlanResult<*> = acceptPlan(encodePlan(changed), "made-test", PlanForm.STORED)

        assertEquals(
            listOf("storyLogoScale: 5.0 is not allowed; $scaleRange"),
            assertIs<PlanResult.Refused>(gate(plan.copy(storyLogoScale = 5.0))).problems
        )
        assertEquals(
            listOf("storyCrop anchorX: 7.0 is not allowed; $anchorRange"),
            assertIs<PlanResult.Refused>(gate(plan.copy(storyCrop = cropped(7.0, 0.5)))).problems
        )
        assertIs<PlanResult.Ok<*>>(gate(plan.copy(storyLogoScale = STORY_LOGO_SCALE, storyCrop = cropped(0.4, 0.15))))
    }

    @Test
    fun `a picture anchor at either end of its range or inside it passes, and any other is refused with a sentence for its class and axis`() {
        val range = "use $MIN_PICTURE_ANCHOR to $MAX_PICTURE_ANCHOR"

        for (anchor in listOf(MIN_PICTURE_ANCHOR, 0.35, MAX_PICTURE_ANCHOR))
            assertEquals(emptyList(), checkPlan(plan.copy(pictureAnchors = PictureAnchors(tall = PictureAnchor(anchor, 1 - anchor)))), "anchor $anchor")

        assertEquals(
            listOf("pictureAnchors tall x: 1.5 is not allowed; $range", "pictureAnchors square y: -0.1 is not allowed; $range"),
            checkPlan(plan.copy(pictureAnchors = PictureAnchors(tall = PictureAnchor(1.5, 0.5), square = PictureAnchor(0.5, -0.1))))
        )
        assertEquals(
            listOf("pictureAnchors wide x: NaN is not allowed; $range"),
            checkPlan(plan.copy(pictureAnchors = PictureAnchors(wide = PictureAnchor(Double.NaN, 0.5))))
        )
    }
}
