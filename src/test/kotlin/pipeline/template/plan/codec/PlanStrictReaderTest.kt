package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import kotlin.test.Test
import kotlin.test.assertEquals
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
        assertEquals(
            PictureMask.ARCH_OUTLINED,
            decoded("\"mask\":\"none\"", "\"mask\":\"archOutlined\"").layouts.skyscraper.picture!!.mask
        )
        assertEquals(
            PictureMask.CIRCLE,
            decoded("\"mask\":\"none\"", "\"mask\":\"circle\"").layouts.skyscraper.picture!!.mask
        )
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
}
