package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.evaluateLength
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Placement
import io.github.clacy44.creative.pipeline.template.plan.direct.law.mirrored
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The story that lays its photograph at the foot (LayoutPlan.storyAtFoot): the photograph across the bottom of the frame, the words from the
 * first row that reaches the safe area with the legal line directly under them, and a plan that does not turn keeps its bytes.
 */
class StoryAtFootTest {
    @Test
    fun `a tall photograph across the top is laid at the foot by the field, with the words starting at row 2 and the legal line under them`() {
        for (reference in referenceDirections) {
            val tall = expandedPlanOf(reference).layouts.tall

            if (!isWindowAcrossTop(tall))
                continue

            val top = assertNotNull(storyShapeOf(tall), reference.file)
            val foot = assertNotNull(storyShapeOf(tall, null, atFoot = true), reference.file)
            val photo = assertNotNull(foot.picture, reference.file).area

            assertEquals(GRID, photo.y + photo.h, "${reference.file}: the photograph reaches the foot of the frame")
            assertEquals(top.picture?.area?.h, photo.h, "${reference.file}: it keeps the rows the top story has")
            assertEquals(2, foot.text.area.y, "${reference.file}: the words start at the first row that reaches the safe area")
            assertEquals(foot.text.area.y + foot.text.area.h, foot.legal.area.y, "${reference.file}: the legal line is directly under the words")
            assertTrue(foot.legal.area.y + foot.legal.area.h <= photo.y, "${reference.file}: and above the photograph")
        }
    }

    @Test
    fun `a story with a crop of its own draws its photograph at that focus and zoom, in the same window`() {
        val tall = expandedPlanOf(referenceDirections.first { isWindowAcrossTop(expandedPlanOf(it).layouts.tall) }).layouts.tall
        val plain = assertNotNull(storyShapeOf(tall, null, atFoot = true)).picture
        val cropped = assertNotNull(storyShapeOf(tall, null, atFoot = true, crop = StoryCrop(PictureFocus.BOTTOM, 130))).picture

        assertEquals(PictureFocus.BOTTOM, cropped?.focus)
        assertEquals(130, cropped?.zoom)
        assertEquals(plain?.area, cropped?.area)
    }

    @Test
    fun `the field is written only where it is true, read back from a stored plan and refused in a model's plain answer`() {
        val plan = expandedPlanOf(referenceDirections.first())

        assertFalse("storyAtFoot" in encodePlan(plan))

        val stored = encodePlan(plan.copy(storyAtFoot = true))
        assertTrue("\"storyAtFoot\":true" in stored)
        assertTrue(assertIs<PlanResult.Ok<*>>(decodePlan(stored, PlanForm.STORED)).value.let { (it as LayoutPlan).storyAtFoot })
        assertIs<PlanResult.Refused>(decodePlan(stored, PlanForm.ANSWER))
    }

    @Test
    fun `the story's exact anchor reaches the image layer's focus, and a plan without an anchor keeps its named focus and its bytes`() {
        val plan = expandedPlanOf(referenceDirections.first { isWindowAcrossTop(expandedPlanOf(it).layouts.tall) })
        val named = StoryCrop(PictureFocus.BOTTOM, 120)
        val anchored = StoryCrop(PictureFocus.BOTTOM, 120, 0.4, 0.15)
        val hero = { crop: StoryCrop -> assertNotNull(assertIs<PlanResult.Ok<Template>>(compilePlan(plan.copy(storyCrop = crop), "anchor")).value.story?.hero) }

        assertEquals(0.5 to 0.7, hero(named).let { it.focusX to it.focusY }, "the named focus stands")
        assertEquals(0.4 to 0.15, hero(anchored).let { it.focusX to it.focusY }, "the anchor is the layer's own focus")
        assertEquals(1.2, hero(anchored).zoom)
        assertFalse("anchorX" in encodePlan(plan.copy(storyCrop = named)), "an absent anchor is never written")
        assertTrue("\"anchorX\":0.4" in encodePlan(plan.copy(storyCrop = anchored)))
        assertEquals(anchored, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(plan.copy(storyCrop = anchored)), PlanForm.STORED)).value.storyCrop)
    }

    @Test
    fun `the story draws its logo at the story's scale in both dimensions, the tall layout at its own, and a plan without the field keeps its bytes`() {
        val plan = expandedPlanOf(referenceDirections.first { isWindowAcrossTop(expandedPlanOf(it).layouts.tall) })
        val built = { scale: Double? -> assertIs<PlanResult.Ok<Template>>(compilePlan(plan.copy(storyLogoScale = scale), "scale")).value }
        val plain = built(null)
        val smaller = built(0.8)
        val logoOf = { template: Template -> assertNotNull(template.story).logo }

        assertEquals(0.8 * lengthValue(logoOf(plain).w), lengthValue(logoOf(smaller).w), 1e-9, "the width is scaled too (a size of the layout's logo scales the height only)")
        assertEquals(0.8 * lengthValue(logoOf(plain).h), lengthValue(logoOf(smaller).h), 1e-9)
        assertEquals(plain.layouts.getValue(AspectClass.TALL).logo, smaller.layouts.getValue(AspectClass.TALL).logo, "the tall layout's logo is its own")
        assertFalse("storyLogoScale" in encodePlan(plan), "an absent scale is never written")
        assertTrue("\"storyLogoScale\":0.8" in encodePlan(plan.copy(storyLogoScale = 0.8)))
        assertEquals(0.8, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(plan.copy(storyLogoScale = 0.8)), PlanForm.STORED)).value.storyLogoScale)
        assertIs<PlanResult.Refused>(decodePlan(encodePlan(plan.copy(storyLogoScale = 0.8)), PlanForm.ANSWER))
    }

    @Test
    fun `a logo at any corner is scaled from its own corner at the story, so the edge or the middle it stands against stays where it was`() {
        val plan = expandedPlanOf(referenceDirections.first { isWindowAcrossTop(expandedPlanOf(it).layouts.tall) })

        for (corner in LogoCorner.entries) {
            val cornered = plan.copy(layouts = plan.layouts.copy(tall = plan.layouts.tall.copy(logo = PlanLogo(corner, LogoSize.REGULAR))))
            val logoOf = { scale: Double? -> assertNotNull(assertIs<PlanResult.Ok<Template>>(compilePlan(cornered.copy(storyLogoScale = scale), "corner")).value.story).logo }
            val plain = logoOf(null)
            val smaller = logoOf(0.8)
            val at = { box: BoxSpec, name: String ->
                val x = evaluateLength(box.x, 1080.0, 1920.0)
                val y = evaluateLength(box.y, 1080.0, 1920.0)
                val w = evaluateLength(box.w, 1080.0, 1920.0)
                val h = evaluateLength(box.h, 1080.0, 1920.0)

                listOf(x, x + w / 2, x + w, y, y + h / 2, y + h).map { it.also { _ -> name } }
            }
            val was = at(plain, "was")
            val now = at(smaller, "now")

            val horizontal = when (corner) {
                LogoCorner.TOP_LEFT, LogoCorner.BOTTOM_LEFT -> 0
                LogoCorner.TOP, LogoCorner.BOTTOM -> 1
                else -> 2
            }

            val vertical = if (corner in listOf(LogoCorner.TOP_LEFT, LogoCorner.TOP, LogoCorner.TOP_RIGHT)) 3 else 5

            assertEquals(was[horizontal], now[horizontal], 1e-6, "$corner: the logo keeps the edge it stands against across")
            assertEquals(was[vertical], now[vertical], 1e-6, "$corner: and up")
            assertTrue(now[2] - now[0] < was[2] - was[0] - 1.0, "$corner: the box is narrower")
            assertTrue(now[5] - now[3] < was[5] - was[3] - 1.0, "$corner: and lower")
            assertTrue(now[0] >= 0.0 && now[2] <= 1080.0 && now[3] >= 0.0 && now[5] <= 1920.0, "$corner: the box stays on the artboard")
        }
    }

    /** The value of a length that is one term of a unit, such as "0.28w". */
    private fun lengthValue(length: String): Double = Regex("-?[0-9.]+").find(length)!!.value.toDouble()

    @Test
    fun `a tall photograph at the foot is laid across the top by the field, and a plan without the field keeps its bytes`() {
        val plan = expandedPlanOf(referenceDirections.first { isWindowAcrossTop(expandedPlanOf(it).layouts.tall) })
        val tall = plan.layouts.tall.mirrored(Placement(Axis.UPRIGHT, flipRows = true))
        val atFoot = assertNotNull(storyShapeOf(tall))
        val atTop = assertNotNull(storyShapeOf(tall, null, atTop = true))
        val photo = assertNotNull(atTop.picture).area

        assertTrue(isWindowAtFoot(tall), "positive control: the tall layout turned over has its photograph at the foot")
        assertEquals(GRID, assertNotNull(atFoot.picture).area.y + atFoot.picture!!.area.h, "positive control: the story keeps the photograph at the foot where the field is not set")
        assertEquals(0, photo.y, "the photograph is across the top")
        assertTrue(atTop.text.area.y >= photo.h, "and the words are under it")
        assertFalse("storyAtTop" in encodePlan(plan), "an absent field is never written")
        assertTrue("\"storyAtTop\":true" in encodePlan(plan.copy(storyAtTop = true)))
        assertEquals(true, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(plan.copy(storyAtTop = true)), PlanForm.STORED)).value.storyAtTop)
        assertIs<PlanResult.Refused>(decodePlan(encodePlan(plan.copy(storyAtTop = true))))
        assertEquals(listOf("storyAtFoot and storyAtTop: the story's photograph is at the foot or at the top, not both"), checkPlan(plan.copy(storyAtFoot = true, storyAtTop = true)))
    }
}
