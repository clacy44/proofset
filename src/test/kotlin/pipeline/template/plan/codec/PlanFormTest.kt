package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.generate.openai.openAiPlanSchema
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The two forms a plan is read in (PlanForm.kt): a model's plain answer does not carry a direction, a stored plan may,
 * and no schema sent to a provider with a plain plan request states one.
 */
class PlanFormTest {
    private val file = goodPlanFiles.first()
    private val compact = Json.parseToJsonElement(planText(file)).jsonObject
    private val plain: LayoutPlan = readPlan(file)
    private val plainKeys = "name, idea, type, layouts, headlineAccent, typeSet, banners, angle"
    private val refusedSentence = "Not valid layout data: the top level has the key \"direction\", which is not one of: $plainKeys."

    private fun withDirection(plan: LayoutPlan): LayoutPlan = plan.copy(direction = referenceDirections.first().answer.direction)

    private fun problems(text: String, form: PlanForm?): List<String> {
        val result = if (form == null) decodePlan(text) else decodePlan(text, form)

        return assertIs<PlanResult.Refused>(result, text.take(60)).problems
    }

    @Test
    fun `a plain answer that holds a direction key is refused as an unknown key, whatever the key holds, and the sentence lists the keys as before`() {
        val texts = listOf(
            encodePlan(withDirection(plain)),
            JsonObject(compact + ("direction" to JsonObject(emptyMap()))).toString(),
            JsonObject(compact + ("direction" to JsonNull)).toString()
        )

        for (text in texts) {
            assertEquals(listOf(refusedSentence), problems(text, null), text.takeLast(60))
            assertEquals(listOf(refusedSentence), problems(text, PlanForm.ANSWER), text.takeLast(60))
        }
    }

    @Test
    fun `a stored plan with a direction is read back as it was, and written again as it was written`() {
        for (reference in referenceDirections) {
            val directed = plain.copy(direction = reference.answer.direction)
            val written = encodePlan(directed)
            val read = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED), reference.file).value
            assertEquals(directed, read, reference.file)
            assertEquals(written, encodePlan(read), reference.file)
        }
    }

    /**
     * The sentence of the stored form lists every key of a plan, so it ends with the keys the studio sets: the rows, the foot, the crop and, added by the story merge,
     * the story's logo scale, and last the picture anchors the clearing of the full photographs sets for a class. (The crop's two anchors, also added by the story merge, are keys inside
     * storyCrop and each class's anchor has an x and a y inside pictureAnchors; no model sets any of the four.)
     */
    @Test
    fun `a text with no direction is read alike in both forms, and a stored plan refuses what a plain one refuses and lists the studio's keys through pictureAnchors`() {
        val text = compact.toString()
        assertEquals(
            assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text)).value,
            assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text, PlanForm.STORED)).value
        )

        val unknown = JsonObject(compact + ("shade" to JsonObject(emptyMap()))).toString()
        val head = "Not valid layout data: the top level has the key \"shade\", which is not one of: $plainKeys"
        assertEquals(listOf("$head."), problems(unknown, null))
        assertEquals(listOf("$head, direction, storyRows, storyAtFoot, storyAtTop, storyCrop, storyLogoScale, pictureAnchors."), problems(unknown, PlanForm.STORED))
    }

    @Test
    fun `a stored plan with a direction passes the gate of acceptPlan, and the same text as an answer does not`() {
        val text = encodePlan(withDirection(plain))
        val accepted = assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(text, "made-test", PlanForm.STORED)).value
        assertEquals(referenceDirections.first().answer.direction, accepted.plan.direction)
        assertEquals(listOf(refusedSentence), assertIs<PlanResult.Refused>(acceptPlan(text, "made-test")).problems)
    }

    private val shapeKeys = "background, panels, picture, text, button, legal, logo, badge"
    private val layoutKeys = "skyscraper, tall, portrait, square, landscape"

    private val seam = Seam(SeamShape.DIAGONAL, lean = 24)
    private val riders = listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT, at = 30))

    private fun unknown(path: String, key: String, keys: String) =
        "Not valid layout data: $path has the key \"$key\", which is not one of: $keys."

    @Test
    fun `an answer with the wide or the strip layout, or with a shape's seam or riders, is refused where the key stands`() {
        val layouts = basePlan.layouts
        val cases = mapOf(
            basePlan.copy(layouts = layouts.copy(wide = layouts.landscape)) to unknown("$.layouts", "wide", layoutKeys),
            basePlan.copy(layouts = layouts.copy(strip = layouts.landscape)) to unknown("$.layouts", "strip", layoutKeys),
            basePlan.withShape(AspectClass.SQUARE) { it.copy(seam = seam) } to unknown("$.layouts.square", "seam", shapeKeys),
            basePlan.withShape(AspectClass.TALL) { it.copy(riders = riders) } to unknown("$.layouts.tall", "riders", shapeKeys)
        )

        for ((plan, sentence) in cases) {
            val text = encodePlan(plan)
            assertEquals(listOf(sentence), problems(text, null), sentence)
            assertEquals(listOf(sentence), problems(text, PlanForm.ANSWER), sentence)
        }
    }

    @Test
    fun `a stored plan that holds a wide, a strip, a seam, riders and a direction is read back and written again as it was`() {
        val layouts = basePlan.layouts
        val stored = basePlan.withShape(AspectClass.SQUARE) { it.copy(seam = seam, riders = riders) }
            .let { it.copy(layouts = it.layouts.copy(wide = layouts.landscape, strip = layouts.landscape)) }
            .let { withDirection(it) }
        val written = encodePlan(stored)

        for (key in listOf("\"direction\"", "\"wide\"", "\"strip\"", "\"seam\"", "\"riders\""))
            assertTrue(key in written, key)

        val read = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED)).value
        assertEquals(stored, read)
        assertEquals(written, encodePlan(read))
    }

    @Test
    fun `no schema of a plain plan request states a direction, the one the studio sets or the one a provider is sent`() {
        val keys = listOf("name", "idea", "type", "layouts", "headlineAccent", "typeSet", "banners", "angle")
        assertEquals(keys, planSchema.getValue("properties").jsonObject.keys.toList())
        assertEquals(keys, geminiPlanSchema().getValue("properties").jsonObject.keys.toList())
        assertEquals(keys, openAiPlanSchema().getValue("properties").jsonObject.keys.toList())

        for (text in listOf(planSchemaText, geminiPlanSchema().toString(), openAiPlanSchema().toString()))
            assertFalse("direction" in text.lowercase(), text.take(80))
    }
}
