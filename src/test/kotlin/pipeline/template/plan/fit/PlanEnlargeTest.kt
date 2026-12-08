package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"
private const val WORKED_ARCH = "src/main/resources/layouts/worked/arch.json"
private const val WORKED_ORBIT = "src/main/resources/layouts/worked/orbit.json"
private const val WORKED_DIAGONAL = "src/main/resources/layouts/worked/diagonal.json"
private const val LIVE_ARCH = "src/test/resources/layout-live-batch/live-batch-arch-product-too-small-in-tall-and-portrait.json"
private const val LIVE_DIAGONAL = "src/test/resources/layout-live-batch/live-batch-diagonal-panels-over-the-product-in-five-shapes.json"
private const val LIVE_ORBIT = "src/test/resources/layout-live-batch/live-batch-orbit-product-too-small-in-tall-portrait-and-square.json"
private const val STRIP = "src/test/resources/layout-plans/owner-run-product-cut-to-a-strip.json"

private fun Area.holds(other: Area) = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

/**
 * A plan whose only fault is a product drawn under the size floor is given larger windows by the studio; any other plan
 * is left as it is.
 */
class PlanEnlargeTest {
    private val pictures = listOf(
        LabeledFacts("product 1", "hero/hot-cake-mix", measurePicture(ImageIO.read(Path.of(PACK_SHOT_FILE).toFile())))
    )
    private val copy = proofCampaignOf(migasol).copy.getValue("en")
    private val formats = builtInFormats()

    private fun accepted(plan: LayoutPlan): AcceptedPlan = AcceptedPlan(plan, compiled(plan))

    private fun fitted(plan: LayoutPlan): AcceptedPlan = fitPlan(
        accepted(plan),
        formats,
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    ).accepted

    private fun findings(of: AcceptedPlan) = pictureFindings(
        of.template,
        formats,
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    )

    private fun enlarged(plan: LayoutPlan): EnlargedPlan? = enlargeToSizeFloor(
        fitted(plan),
        formats,
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    )

    /**
     * The studio's worked arch plan with the window of its tall layout drawn one cell in on every side, which leaves
     * the product under the floor and the room around the window free. Applied twice to the tall layout (see [roomy]):
     * the half-page, the tall shape alone since the story is laid out as a square (StoryFrame.kt), still draws the
     * product above the floor after one cell.
     */
    private fun shrunk(plan: LayoutPlan, shape: AspectClass): LayoutPlan = plan.withShape(shape) { layout ->
        val picture = checkNotNull(layout.picture)
        layout.copy(picture = picture.copy(area = picture.area.let { Area(it.x + 1, it.y + 1, it.w - 2, it.h - 2) }))
    }

    private val worked: LayoutPlan by lazy { readPlan(WORKED_ARCH) }

    private val roomy: LayoutPlan by lazy { shrunk(shrunk(worked, AspectClass.TALL), AspectClass.TALL) }

    /**
     * The worked plan with the window of its portrait layout drawn one cell in and that of its tall layout (the
     * half-page) at 3 by 2 cells: both draw the product under the floor, and the plan still passes the written rules.
     */
    private val twoShapes: LayoutPlan by lazy {
        shrunk(worked, AspectClass.PORTRAIT).withShape(AspectClass.TALL) { layout -> layout.copy(picture = checkNotNull(layout.picture).copy(area = Area(5, 9, 3, 2))) }
    }

    @Test
    fun `the arch answer of the live batch is no longer refused for the size floor in the tall shape, which is the half-page alone since the story is laid out as a square`() {
        // It was refused there when the story was a tall size (the product drawn at 14.8% of the artboard at 1080 by
        // 1920); the half-page draws it above the floor of 20.
        assertEquals(emptyList(), findings(fitted(readPlan(LIVE_ARCH))).map { it.kind to it.shape }.distinct())
    }

    @Test
    fun `a plan whose only fault is the size floor in one shape gets a larger window there, and no other shape changes`() {
        val before = fitted(roomy)
        assertEquals(
            listOf(Kind.SIZE to AspectClass.TALL),
            findings(before).map { it.kind to it.shape }.distinct(),
            "the plan is refused for the size floor alone"
        )
        val made = assertNotNull(enlargeToSizeFloor(before, formats, copy, migasol.tokens, exampleFonts, pictures))
        val growth = made.growth.single()
        assertEquals(AspectClass.TALL, growth.shape)
        assertTrue(growth.cellsAfter > growth.cellsBefore, growth.toString())
        assertEquals(before.plan.layouts.tall.picture!!.area, growth.before)
        assertEquals(growth.after, made.accepted.plan.layouts.tall.picture!!.area)
        for (shape in planShapes - AspectClass.TALL) assertEquals(
            before.plan.layouts[shape],
            made.accepted.plan.layouts[shape],
            "the ${shape.word} layout is as it was"
        )
        assertEquals(
            before.plan.layouts.tall.copy(picture = null),
            made.accepted.plan.layouts.tall.copy(picture = null),
            "only the window of the tall layout changed"
        )
    }

    @Test
    fun `the plan that comes back passes the written rules, compiles and draws the product at the floor in every shape`() {
        val made = assertNotNull(enlarged(roomy))
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
        assertEquals(emptyList(), findings(made.accepted).map { it.sentence }, "no picture rule finds a fault in it")
        assertEquals(
            emptyList(),
            pictureProblems(made.accepted.template, formats, copy, migasol.tokens, exampleFonts, pictures)
        )
    }

    @Test
    fun `the window grows one step at a time and is taken at the first size that meets the floor, here one cell on every side`() {
        val made = assertNotNull(enlarged(roomy))
        assertEquals(Area(6, 9, 2, 1), made.growth.single().before)
        assertEquals(Area(5, 8, 4, 3), made.growth.single().after)
        assertEquals(2, made.growth.single().cellsBefore)
        assertEquals(12, made.growth.single().cellsAfter)
    }

    @Test
    fun `two shapes that are both under the floor are both enlarged, each as its own room allows`() {
        val made = assertNotNull(enlarged(twoShapes))
        assertEquals(listOf(AspectClass.TALL, AspectClass.PORTRAIT), made.growth.map { it.shape })
        assertEquals(emptyList(), findings(made.accepted))
    }

    @Test
    fun `every window grows only into the room the plan gives it, never over the words, the legal line, the button or the badge, and always holds the window it had`() {
        for ((name, plan) in listOf("one shape" to roomy, "two shapes" to twoShapes)) {
            val made = assertNotNull(enlarged(plan), name)
            assertTrue(made.growth.isNotEmpty(), name)
            for (g in made.growth) {
                val layout = made.accepted.plan.layouts[g.shape]!!
                val others = listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area)
                assertTrue(
                    others.none { g.after.shares(it) },
                    "$name, ${g.shape.word}: the larger window ${g.after} shares a cell with one of $others"
                )
                assertTrue(
                    g.after.holds(g.before),
                    "$name, ${g.shape.word}: the larger window ${g.after} holds the window it had, ${g.before}"
                )
                assertEquals(
                    g.after,
                    layout.picture!!.area,
                    "$name, ${g.shape.word}: the plan that comes back has the larger window"
                )
            }
        }
    }

    @Test
    fun `a plan under the floor in a shape whose window has no free room is not enlarged, though the floor is its only fault`() {
        val orbit = shrunk(readPlan(WORKED_ORBIT), AspectClass.PORTRAIT)
        assertEquals(
            listOf(Kind.SIZE to AspectClass.PORTRAIT),
            findings(fitted(orbit)).map { it.kind to it.shape }.distinct()
        )
        assertNull(enlarged(orbit))
    }

    @Test
    fun `a window with no room to grow, as the live batch's tall window has between the words and the badge, is not enlarged`() {
        assertNull(enlarged(readPlan(LIVE_ARCH)))
    }

    @Test
    fun `a plan that has another fault as well, or a different one, is not enlarged`() {
        assertNull(enlarged(readPlan(LIVE_DIAGONAL)), "panels over the product")
        // The tall window is only too small, but the portrait window is a strip of two cells that cuts the product: the
        // size floor is not the only fault, so nothing is enlarged.
        val mixed = roomy.withShape(AspectClass.PORTRAIT) { it.copy(picture = it.picture!!.copy(area = Area(10, 6, 2, 6))) }
        assertEquals(setOf(Kind.SIZE, Kind.CUT), findings(fitted(mixed)).map { it.kind }.toSet())
        assertNull(enlarged(mixed), "the size floor and a cut product")
        val cutAndSmall = shrunk(readPlan(WORKED_DIAGONAL), AspectClass.TALL)
        assertEquals(
            setOf(Kind.CUT, Kind.SIZE),
            findings(fitted(cutAndSmall)).map { it.kind }.toSet(),
            "the tall window is both cut and small"
        )
        assertNull(enlarged(cutAndSmall))
        assertNull(enlarged(readPlan(STRIP)), "the product cut to a strip")
    }

    @Test
    fun `a plan with no fault in its pictures comes back as null, which is no enlargement`() {
        assertEquals(emptyList(), findings(fitted(readPlan(LIVE_ORBIT))))
        assertNull(enlarged(readPlan(LIVE_ORBIT)))
    }
}
