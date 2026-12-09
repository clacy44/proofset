package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.brand
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The plan's tone of the picture (PictureTone): how it is read and written, what it asks of the schema, and what it
 * compiles to.
 */
class PlanToneTest {
    private val base: LayoutPlan = basePlan

    private fun read(text: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text), text).value

    private fun withTone(tone: PictureTone, shape: AspectClass = AspectClass.SQUARE): LayoutPlan = base.withShape(shape) { layout ->
        layout.copy(
            picture = checkNotNull(layout.picture) { "the example plan has no picture in $shape" }.copy(tone = tone)
        )
    }

    private fun heroOf(plan: LayoutPlan, shape: AspectClass = AspectClass.SQUARE): HeroSpec {
        val layout: ClassLayout = compiled(plan).layouts.getValue(shape)
        return checkNotNull(layout.hero)
    }

    @Test
    fun `a plan with no tone reads as none, writes no tone and compiles to a hero with none`() {
        assertTrue(planShapes.all { checkNotNull(base.layouts[it]).picture?.tone != PictureTone.MONO })
        assertFalse("tone" in encodePlan(base))
        assertFalse("tone" in compactPlanText(base))
        assertEquals(ImageTone(), heroOf(base).tone)
        assertFalse("tone" in encodeTemplate(compiled(base)), "a compiled template without a tone has the bytes it had")
    }

    @Test
    fun `a plan with a tone reads back to the same plan from its stored and its compact text, and writes the word`() {
        for ((word, tone) in listOf("mono" to PictureTone.MONO, "tinted" to PictureTone.TINTED)) {
            val plan = withTone(tone)
            val text = encodePlan(plan)
            assertTrue("\"tone\":\"$word\"" in text.replace(Regex("\\s"), ""), text)
            assertEquals(plan, read(text))
            assertEquals(plan, read(compactPlanText(plan)))
        }
        assertEquals(
            base,
            read(encodePlan(withTone(PictureTone.NONE))),
            "an explicit none is the same plan and is not written"
        )
        assertFalse("tone" in encodePlan(withTone(PictureTone.NONE)))
    }

    @Test
    fun `a word that is not one of the four, a null and a number are refused with sentences that name the four words`() {
        fun refusal(raw: String): List<String> {
            val tree = Json.parseToJsonElement(planWithToneText(raw))
            return (decodePlan(Json.encodeToString(JsonObject.serializer(), tree.jsonObject)) as PlanResult.Refused).problems
        }
        assertEquals(listOf("Not valid layout data: $.layouts.square.picture.tone is \"sepia\", which is not one of: none, mono, tinted, deep."), refusal("\"sepia\""))
        assertEquals(listOf("Not valid layout data: $.layouts.square.picture.tone must be one of the words none, mono, tinted, deep, not null."), refusal("null"))
        assertEquals(listOf("Not valid layout data: $.layouts.square.picture.tone must be one of the words none, mono, tinted, deep, not a number."), refusal("2"))
    }

    private fun planWithToneText(raw: String): String {
        val tree = Json.parseToJsonElement(planText(goodPlanFiles.first())).jsonObject
        val layouts = tree.getValue("layouts").jsonObject
        val square = layouts.getValue("square").jsonObject
        val picture = square.getValue("picture").jsonObject + ("tone" to Json.parseToJsonElement(raw))
        return JsonObject(tree + ("layouts" to JsonObject(layouts + ("square" to JsonObject(square + ("picture" to JsonObject(picture))))))).toString()
    }

    @Test
    fun `the schema lists the tone as a property of the picture that is not required, with its four words`() {
        val picture = planSchema
            .getValue("properties")
            .jsonObject
            .getValue("layouts")
            .jsonObject
            .getValue("properties")
            .jsonObject
            .getValue("square")
            .jsonObject
            .getValue("properties")
            .jsonObject
            .getValue("picture")
            .jsonObject
        assertEquals(
            listOf("area", "mask", "focus", "zoom", "tone"),
            picture.getValue("properties").jsonObject.keys.toList()
        )
        assertEquals(
            listOf("area", "mask", "focus", "zoom"),
            picture.getValue("required").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(
            listOf("none", "mono", "tinted", "deep"),
            picture.getValue("properties").jsonObject.getValue("tone").jsonObject.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        )
    }

    @Test
    fun `mono compiles to a mono hero tone and tinted to the layout's background color at the default amount, in every shape`() {
        for (shape in planShapes) {
            val picture = checkNotNull(base.layouts[shape]).picture ?: continue
            val background = checkNotNull(base.layouts[shape]).background
            assertEquals(ImageTone(ToneMode.MONO), heroOf(withTone(PictureTone.MONO, shape), shape).tone, shape.word)
            assertEquals(
                ImageTone(ToneMode.TINTED, brand(background)),
                heroOf(withTone(PictureTone.TINTED, shape), shape).tone,
                shape.word
            )
            assertIs<Picture>(picture)
        }
    }

    @Test
    fun `the prompt tells the model the tone words in one sentence`() {
        val prompt = planSystemPrompt()
        assertTrue(
            "tone is optional, one of \"none\", \"mono\", \"tinted\", \"deep\": mono is black and white" in prompt
        )
        assertTrue("\"tone\":.." in prompt)
    }
}