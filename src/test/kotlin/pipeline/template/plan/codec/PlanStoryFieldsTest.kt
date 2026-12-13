package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.generate.openai.openAiPlanSchema
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchors
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.studio.design.layout.planDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The three fields the story merge added to a stored plan: the story crop's two anchor fractions (StoryCrop.anchorX and anchorY) and the story's own logo scale
 * (LayoutPlan.storyLogoScale). The studio sets all three and never asks a model for them. A model's plain answer that carries one is refused as an unknown key, no schema or
 * prompt sent to a model states them, and a stored plan is read with the strict pass's kind check: a decimal is a number, not text and not true or false. The clearing of the full
 * photographs added a fourth studio key, pictureAnchors (an anchor with an x and a y for each class it placed); it is held to the same account here.
 */
class PlanStoryFieldsTest {
    private val plain: LayoutPlan = basePlan
    private val plainKeys = "name, idea, type, layouts, headlineAccent, typeSet, banners, angle"
    private val stored = plain.copy(storyCrop = StoryCrop(PictureFocus.BOTTOM, 120, 0.4, 0.15), storyLogoScale = 0.8)
    private val storedText = encodePlan(stored)

    private fun refusals(text: String, form: PlanForm?): List<String> {
        val result = if (form == null) decodePlan(text) else decodePlan(text, form)

        return assertIs<PlanResult.Refused>(result, text.takeLast(80)).problems
    }

    private fun stored(text: String): PlanResult<LayoutPlan> = decodePlan(text, PlanForm.STORED)

    private fun with(from: String, to: String): String {
        check(from in storedText) { "anchor missing: $from" }

        return storedText.replaceFirst(from, to)
    }

    @Test
    fun `a stored plan with the anchors and the logo scale is read back as it was and written again as it was written, and a plan without them is written without the keys`() {
        assertTrue("\"storyLogoScale\":0.8" in storedText, storedText.takeLast(80))
        assertTrue("\"anchorX\":0.4" in storedText && "\"anchorY\":0.15" in storedText, storedText.takeLast(120))

        val read = assertIs<PlanResult.Ok<LayoutPlan>>(stored(storedText)).value
        assertEquals(stored, read)
        assertEquals(storedText, encodePlan(read))

        val without = encodePlan(plain)
        assertFalse("storyLogoScale" in without || "anchorX" in without || "storyCrop" in without)
    }

    @Test
    fun `a model answer that carries the logo scale or the crop with its anchors is refused where the key stands, and the sentence leaves the keys out`() {
        val compact = Json.parseToJsonElement(planText(goodPlanFiles.first())).jsonObject
        val crop = JsonObject(
            mapOf(
                "focus" to JsonPrimitive("bottom"),
                "zoom" to JsonPrimitive(120),
                "anchorX" to JsonPrimitive(0.4),
                "anchorY" to JsonPrimitive(0.15)
            )
        )
        val cases = mapOf(
            "storyLogoScale" to JsonObject(compact + ("storyLogoScale" to JsonPrimitive(0.8))).toString(),
            "storyCrop" to JsonObject(compact + ("storyCrop" to crop)).toString(),
            "storyLogoScale" to encodePlan(plain.copy(storyLogoScale = 0.8))
        )

        for ((key, text) in cases) {
            val sentence = "Not valid layout data: the top level has the key \"$key\", which is not one of: $plainKeys."

            assertEquals(listOf(sentence), refusals(text, null), key)
            assertEquals(listOf(sentence), refusals(text, PlanForm.ANSWER), key)
        }
    }

    @Test
    fun `no schema and no prompt sent to a model for a plain plan states the logo scale, the crop or its anchors, and none writes a number type`() {
        val words = listOf("storylogoscale", "storycrop", "anchorx", "anchory", "pictureanchors")

        for (text in listOf(planSchemaText, geminiPlanSchema().toString(), openAiPlanSchema().toString(), planSystemPrompt()))
            for (word in words)
                assertFalse(word in text.lowercase(), word + " in " + text.take(80))

        assertFalse("\"number\"" in planSchemaText, "the schema sent to a model writes no decimal")
    }

    @Test
    fun `the strict pass refuses a logo scale or an anchor written as text, as true or false, or not finite, with a sentence that names the path and says a number`() {
        val cases = mapOf(
            with("\"storyLogoScale\":0.8", "\"storyLogoScale\":\"0.8\"") to "Not valid layout data: $.storyLogoScale must be a number, not text.",
            with("\"storyLogoScale\":0.8", "\"storyLogoScale\":true") to "Not valid layout data: $.storyLogoScale must be a number, not true or false.",
            with("\"storyLogoScale\":0.8", "\"storyLogoScale\":[0.8]") to "Not valid layout data: $.storyLogoScale must be a number, not a list.",
            with("\"storyLogoScale\":0.8", "\"storyLogoScale\":1e999") to "Not valid layout data: $.storyLogoScale is \"1e999\"; write a finite number.",
            with("\"anchorX\":0.4", "\"anchorX\":\"0.4\"") to "Not valid layout data: $.storyCrop.anchorX must be a number, not text.",
            with("\"anchorY\":0.15", "\"anchorY\":false") to "Not valid layout data: $.storyCrop.anchorY must be a number, not true or false."
        )

        for ((text, sentence) in cases)
            assertEquals(listOf(sentence), refusals(text, PlanForm.STORED), sentence)
    }

    @Test
    fun `the strict pass lets a decimal through however it is written, a whole number for a decimal, and a null for an absent field`() {
        for (written in listOf("0.8", "8e-1", "0.80", "1", "0")) {
            val read = assertIs<PlanResult.Ok<LayoutPlan>>(stored(with("\"storyLogoScale\":0.8", "\"storyLogoScale\":$written")), written).value

            assertEquals(written.toDouble(), read.storyLogoScale)
        }

        val nulls = with("\"storyLogoScale\":0.8", "\"storyLogoScale\":null")

        assertEquals(null, assertIs<PlanResult.Ok<LayoutPlan>>(stored(nulls)).value.storyLogoScale)
    }

    @Test
    fun `a stored plan with picture anchors is read back as it was and written again as it was written, a plan without them is written without the key, and the digest of one without is the digest it had`() {
        val anchored = plain.copy(pictureAnchors = PictureAnchors(tall = PictureAnchor(0.5, 0.4), square = PictureAnchor(0.35, 0.5)))
        val text = encodePlan(anchored)

        assertTrue("\"pictureAnchors\":{\"tall\":{\"x\":0.5,\"y\":0.4},\"square\":{\"x\":0.35,\"y\":0.5}}" in text, text.takeLast(120))
        assertEquals(anchored, assertIs<PlanResult.Ok<LayoutPlan>>(stored(text)).value)
        assertEquals(text, encodePlan(assertIs<PlanResult.Ok<LayoutPlan>>(stored(text)).value))
        assertFalse("pictureAnchors" in encodePlan(plain))
        assertEquals(planDigest(plain), planDigest(plain.copy(pictureAnchors = null)))
        assertTrue(planDigest(plain) != planDigest(anchored), "an anchor changes the digest")
    }

    @Test
    fun `a model answer that carries picture anchors is refused where the key stands, and the sentence leaves the key out`() {
        val compact = Json.parseToJsonElement(planText(goodPlanFiles.first())).jsonObject
        val anchors = JsonObject(mapOf("tall" to JsonObject(mapOf("x" to JsonPrimitive(0.5), "y" to JsonPrimitive(0.4)))))
        val sentence = "Not valid layout data: the top level has the key \"pictureAnchors\", which is not one of: $plainKeys."

        for (text in listOf(JsonObject(compact + ("pictureAnchors" to anchors)).toString(), encodePlan(plain.copy(pictureAnchors = PictureAnchors(tall = PictureAnchor(0.5, 0.4)))))) {
            assertEquals(listOf(sentence), refusals(text, null))
            assertEquals(listOf(sentence), refusals(text, PlanForm.ANSWER))
        }
    }

    @Test
    fun `the strict pass refuses a picture anchor written as text or as true or false, or with one of its two numbers missing, with the path`() {
        val text = encodePlan(plain.copy(pictureAnchors = PictureAnchors(tall = PictureAnchor(0.5, 0.4))))
        val cases = mapOf(
            text.replace("\"x\":0.5", "\"x\":\"0.5\"") to "Not valid layout data: $.pictureAnchors.tall.x must be a number, not text.",
            text.replace("\"y\":0.4", "\"y\":true") to "Not valid layout data: $.pictureAnchors.tall.y must be a number, not true or false."
        )

        for ((changed, sentence) in cases)
            assertEquals(listOf(sentence), refusals(changed, PlanForm.STORED), sentence)

        assertTrue(refusals(text.replace("\"x\":0.5,", ""), PlanForm.STORED).single().contains("pictureAnchors.tall"), "a missing number is refused at its path")
    }
}
