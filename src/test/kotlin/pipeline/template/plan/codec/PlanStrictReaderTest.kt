package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** The strict reader: a key given twice, and a number or a true/false given as a string, are refused as layout data. */
class PlanStrictReaderTest {
    private val compact = Json.parseToJsonElement(planText(goodPlanFiles.first())).toString()

    private fun refused(from: String, to: String) {
        check(from in compact) { "anchor missing: $from" }
        val result = decodePlan(compact.replaceFirst(from, to))
        val problems = assertIs<PlanResult.Refused>(result, to).problems
        assertTrue(problems.single().startsWith("Not valid layout data: "), problems.toString())
    }

    @Test
    fun `a key given twice is refused, at the top and inside an area`() {
        refused("{\"name\":\"Split Window\"", "{\"name\":\"Split Window\",\"name\":\"Other Name\"")
        refused("\"type\":\"diagonal\"", "\"type\":\"diagonal\",\"type\":\"orbit\"")
        refused("\"area\":{\"x\":0,", "\"area\":{\"x\":0,\"x\":5,")
    }

    @Test
    fun `a number or a true or false written as a string is refused`() {
        refused("\"zoom\":100", "\"zoom\":\"100\"")
        refused("\"area\":{\"x\":0,", "\"area\":{\"x\":\"0\",")
        refused("\"overPicture\":false", "\"overPicture\":\"false\"")
    }

    @Test
    fun `the words circle, ring, archOutlined and circleOutlined are read, and a word that only resembles one is refused`() {
        fun decoded(from: String, to: String) = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(compact.replaceFirst(from, to))).value
        assertEquals(
            PanelShape.CIRCLE,
            decoded("\"shape\":\"rect\"", "\"shape\":\"circle\"").layouts.skyscraper.panels.first().shape
        )
        assertEquals(
            PanelShape.RING,
            decoded("\"shape\":\"rect\"", "\"shape\":\"ring\"").layouts.skyscraper.panels.first().shape
        )
        assertEquals(PictureMask.ARCH_OUTLINED, decoded("\"mask\":\"none\"", "\"mask\":\"archOutlined\"").layouts.skyscraper.picture!!.mask)
        assertEquals(PictureMask.CIRCLE, decoded("\"mask\":\"none\"", "\"mask\":\"circle\"").layouts.skyscraper.picture!!.mask)
        assertEquals(
            PictureMask.CIRCLE_OUTLINED,
            decoded("\"mask\":\"none\"", "\"mask\":\"circleOutlined\"").layouts.skyscraper.picture!!.mask
        )

        for (word in listOf("Circle", "circle ", "arch_outlined", "archoutlined", "round", "circleOutline")) {
            val result = decodePlan(compact.replaceFirst("\"mask\":\"none\"", "\"mask\":\"$word\""))
            assertIs<PlanResult.Refused>(result, word)
        }
    }

    @Test
    fun `a whole number with a leading zero or an exponent is refused`() {
        refused("\"zoom\":100", "\"zoom\":0100")
        refused("\"zoom\":100", "\"zoom\":1e2")
    }

    /** The example plan with a diagonal seam and a band on its square, as the plan is written: compact JSON. */
    private val seamed: LayoutPlan = basePlan.withShape(AspectClass.SQUARE) {
        it.copy(
            seam = Seam(SeamShape.DIAGONAL, lean = 24),
            riders = listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT, at = 30))
        )
    }

    private val seamedText = encodePlan(seamed)

    private fun refusedSeam(from: String, to: String, sentence: String) {
        check(from in seamedText) { "anchor missing: $from" }
        val problems = assertIs<PlanResult.Refused>(decodePlan(seamedText.replaceFirst(from, to), PlanForm.STORED), to).problems
        assertEquals(listOf("Not valid layout data: $sentence."), problems)
    }

    @Test
    fun `the keys of a seam, its riders, the wide and the strip may be left out, so a plan written before them is read`() {
        for (key in listOf("\"seam\"", "\"riders\"", "\"wide\"", "\"strip\"", "\"angle\"", "\"direction\""))
            assertFalse(key in compact, "the example plan writes no $key")

        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(compact)).value
        assertEquals(null, plan.layouts.square.seam)
        assertEquals(emptyList(), plan.layouts.square.riders)
        assertEquals(null, plan.layouts.wide)
        assertEquals(null, plan.layouts.strip)
    }

    @Test
    fun `a seam and a rider are written with only the keys that are not their defaults, and read back as they were`() {
        assertTrue("\"seam\":{\"shape\":\"diagonal\",\"lean\":24}" in seamedText, seamedText)
        assertTrue("\"riders\":[{\"kind\":\"band\",\"side\":\"photo\",\"color\":\"accent\",\"at\":30}]" in seamedText, seamedText)
        assertEquals(seamed, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(seamedText, PlanForm.STORED)).value)

        val wide = basePlan.copy(layouts = basePlan.layouts.copy(wide = basePlan.layouts.landscape))
        assertEquals(wide, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(wide), PlanForm.STORED)).value)
        assertTrue("\"wide\":{" in encodePlan(wide))
    }

    @Test
    fun `a seam with a key that is not its, a rider with a word outside its list or a key left out, and riders that are not a list are refused`() {
        refusedSeam(
            "\"shape\":\"diagonal\"",
            "\"shape\":\"diagonal\",\"tilt\":3",
            "$.layouts.square.seam has the key \"tilt\", which is not one of: shape, lean, rise, bulge, depth"
        )
        refusedSeam("\"shape\":\"diagonal\",", "", "$.layouts.square.seam is missing the key \"shape\"")
        refusedSeam(
            "\"shape\":\"diagonal\"",
            "\"shape\":\"wavy\"",
            "$.layouts.square.seam.shape is \"wavy\", which is not one of: straight, diagonal, arc"
        )
        refusedSeam("\"lean\":24", "\"lean\":24.5", "$.layouts.square.seam.lean is \"24.5\"; write a whole number in digits only, with no fraction, exponent, plus sign or leading zero")
        refusedSeam("\"kind\":\"band\"", "\"kind\":\"stripe\"", "$.layouts.square.riders[0].kind is \"stripe\", which is not one of: band, ghost, outline, echo, swath, dots")
        refusedSeam("\"side\":\"photo\",\"color\":\"accent\"", "\"side\":\"photo\"", "$.layouts.square.riders[0] is missing the key \"color\"")
        refusedSeam("\"at\":30", "\"at\":\"30\"", "$.layouts.square.riders[0].at must be a whole number, not text")
        refusedSeam(
            "\"riders\":[{\"kind\":\"band\",\"side\":\"photo\",\"color\":\"accent\",\"at\":30}]",
            "\"riders\":{\"kind\":\"band\"}",
            "$.layouts.square.riders must be a list, not an object"
        )
    }
}
