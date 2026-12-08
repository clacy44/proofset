package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Answers that are too big, out of range, carry a key the language does not have or a name that is not safe: each is
 * refused with sentences and gives no plan and no template. Built from the example plan with one thing changed, and
 * named by what is wrong.
 */
class PlanRefusalTest {
    private val example = Json.parseToJsonElement(planText(goodPlanFiles.first())).let { it as JsonObject }

    private fun JsonObject.with(vararg changes: Pair<String, JsonElement>) = JsonObject(this + changes)

    private fun JsonObject.inShape(shape: String, change: (JsonObject) -> JsonObject): JsonObject {
        val layouts = getValue("layouts") as JsonObject
        return with("layouts" to layouts.with(shape to change(layouts.getValue(shape) as JsonObject)))
    }

    private fun refusal(text: String): List<String> = assertIs<PlanRefused>(
        acceptPlan(text, "made-test"),
        text.take(80)
    ).problems

    private fun refusal(plan: JsonObject): List<String> = refusal(plan.toString())

    @Test
    fun `an oversized answer is refused before it is read, with the number of characters`() {
        val text = "x".repeat(5 * 1024 * 1024)
        assertEquals(listOf("The answer has 5242880 characters; at most 24000 are read."), refusal(text))
        assertEquals(
            listOf("The answer has 24001 characters; at most 24000 are read."),
            refusal(example.toString().padEnd(24_001, ' '))
        )
    }

    @Test
    fun `an answer of exactly the limit is read`() {
        val padded = example.toString() + " ".repeat(MAX_PLAN_TEXT - example.toString().length)
        assertEquals(MAX_PLAN_TEXT, padded.length)
        assertIs<PlanOk<*>>(decodePlan(padded))
        assertIs<PlanRefused>(decodePlan(padded + " "))
    }

    @Test
    fun `an oversized list of ten thousand panels is refused by size and one under the size limit by count`() {
        val panel = (example.getValue("layouts") as JsonObject).let { ((it.getValue("square") as JsonObject).getValue("panels") as JsonArray).first() }
        val ten = example.inShape("square") { it.with("panels" to JsonArray(List(10_000) { panel })) }
        assertTrue(refusal(ten).single().startsWith("The answer has "), refusal(ten).toString())
        val some = example.inShape("square") { it.with("panels" to JsonArray(List(100) { panel })) }
        assertTrue(some.toString().length < MAX_PLAN_TEXT)
        assertEquals(listOf("square panels: has 100; use at most 6"), refusal(some))
    }

    @Test
    fun `a number of four hundred digits is refused as layout data`() {
        val digits = "9".repeat(400)
        val text = example.toString().replaceFirst("\"zoom\":100", "\"zoom\":$digits")
        val problems = refusal(text)
        assertEquals(1, problems.size)
        assertTrue(problems.single().startsWith("Not valid layout data: "), problems.single())
        assertTrue(problems.single().length <= "Not valid layout data: ".length + 120 + 1, problems.single())
    }

    @Test
    fun `a whole number past the range of an int, or with a fraction or an exponent, is refused as layout data`() {
        for (value in listOf("2147483648", "-2147483649", "1e3", "1.5", "5.0")) {
            val text = example.toString().replaceFirst("\"zoom\":100", "\"zoom\":$value")
            val sentence = refusal(text).single()
            assertTrue(sentence.startsWith("Not valid layout data: "), "$value: $sentence")
        }
    }

    @Test
    fun `NaN and Infinity, as words or as strings, in place of a number are refused as layout data`() {
        for (value in listOf("NaN", "\"NaN\"", "Infinity", "\"Infinity\"", "-Infinity", "null", "true")) {
            val text = example.toString().replaceFirst("\"zoom\":100", "\"zoom\":$value")
            assertTrue(refusal(text).single().startsWith("Not valid layout data: "), value)
        }
    }

    @Test
    fun `an out-of-range number is refused with the range`() {
        assertEquals(
            listOf("square picture zoom: 5000 is too large; use a whole number from 100 to 180"),
            refusal(example.inShape("square") { shape -> shape.with("picture" to (shape.getValue("picture") as JsonObject).with("zoom" to JsonPrimitive(5000))) })
        )
        assertEquals(
            listOf("square panel 1 opacity: -5 is too small; use a whole number from 20 to 100"),
            refusal(example.inShape("square") { shape ->
                val panels = shape.getValue("panels") as JsonArray
                shape.with("panels" to JsonArray(listOf((panels[0] as JsonObject).with("opacity" to JsonPrimitive(-5))) + panels.drop(1)))
            })
        )
    }

    @Test
    fun `an unexpected key at the top, in a shape or in an area is refused as layout data`() {
        assertTrue(refusal(example.with("template" to JsonPrimitive("diagonal"))).single().startsWith("Not valid layout data: "))
        assertTrue(refusal(example.inShape("square") { it.with("notes" to JsonPrimitive("x")) }).single().startsWith("Not valid layout data: "))
        assertTrue(refusal(example.inShape("square") { shape -> shape.with("legal" to JsonObject(mapOf("area" to JsonObject(mapOf("x" to JsonPrimitive(0), "y" to JsonPrimitive(10), "w" to JsonPrimitive(6), "h" to JsonPrimitive(2), "z" to JsonPrimitive(1)))))) }).single().startsWith("Not valid layout data: "))
    }

    @Test
    fun `a sixth shape, or a wide or strip layout the plan has no business writing, is refused as layout data`() {
        val layouts = example.getValue("layouts") as JsonObject
        for (extra in listOf("wide", "strip", "banner")) {
            val text = example.with("layouts" to layouts.with(extra to layouts.getValue("square"))).toString()
            assertTrue(refusal(text).single().startsWith("Not valid layout data: "), extra)
        }
        val missing = example.with("layouts" to JsonObject(layouts - "landscape"))
        assertTrue(refusal(missing).single().startsWith("Not valid layout data: "))
    }

    @Test
    fun `a missing key, a word outside its list and a value of the wrong kind are refused as layout data`() {
        assertTrue(
            refusal(example.inShape("square") { JsonObject(it - "legal") })
                .single()
                .startsWith("Not valid layout data: ")
        )
        assertTrue(
            refusal(example.with("type" to JsonPrimitive("glass"))).single().startsWith("Not valid layout data: ")
        )
        assertTrue(
            refusal(example.inShape("square") { it.with("background" to JsonPrimitive("#FF0000")) })
                .single()
                .startsWith("Not valid layout data: ")
        )
        assertTrue(
            refusal(example.inShape("square") { it.with("panels" to JsonObject(emptyMap())) })
                .single()
                .startsWith("Not valid layout data: ")
        )
        assertTrue(refusal(example.with("name" to JsonNull)).single().startsWith("Not valid layout data: "))
    }

    @Test
    fun `text that is not JSON, or JSON that is not an object, is refused as layout data`() {
        for (text in listOf("", "I made you a layout!", "{", "[]", "null", "42", "{\"name\":\"x\"}{}", "{'name':'Plan'}")) {
            assertTrue(refusal(text).single().startsWith("Not valid layout data: "), text)
        }
    }

    @Test
    fun `an unsafe name is refused whatever else the plan holds`() {
        for (name in listOf("../../x", "..\\..\\x", "<script>alert(1)</script>", "C:\\x", "a/b", "${'$'}{jndi}", "x\u0000y")) {
            val problems = refusal(example.with("name" to JsonPrimitive(name)))
            assertEquals(1, problems.size, name)
            assertTrue(problems.single().startsWith("name: has a character that is not allowed; use 3 to 32 "), name)
        }
    }

    @Test
    fun `an idea with markup is plain text and is carried as it is, but one with a line break is refused`() {
        assertEquals(emptyList(), checkPlan(readPlan(goodPlanFiles.first()).copy(idea = "<b>Big</b> picture & words")))
        assertEquals(1, refusal(example.with("idea" to JsonPrimitive("one\ntwo"))).size)
    }

    @Test
    fun `one fence is taken off an answer, and nothing else is cleaned up`() {
        val text = example.toString()
        for (fenced in listOf("```json\n$text\n```", "```\n$text\n```", "  ```JSON \r\n$text\r\n```  \n")) assertIs<PlanOk<*>>(decodePlan(fenced), fenced.take(20))
        for (messy in listOf("Here is the plan:\n$text", "$text\nHope that helps!", "```json\n```json\n$text\n```\n```", "{$text}")) {
            assertIs<PlanRefused>(decodePlan(messy), messy.take(20))
        }
    }

    @Test
    fun `a decoder message is quoted only up to its first line and a hundred and twenty characters`() {
        val problems = refusal("{\"name\": " + "\"x\"".repeat(5) + "}")
        assertTrue(problems.single().length <= "Not valid layout data: ".length + 120 + 1)
        assertTrue('\n' !in problems.single())
        assertTrue(problems.single().endsWith("."))
    }

    @Test
    fun `the refusals never give a plan or a template`() {
        assertIs<PlanRefused>(decodePlan("x".repeat(MAX_PLAN_TEXT + 1)))
        assertIs<PlanRefused>(acceptPlan("{}", "made-test"))
        assertIs<PlanRefused>(acceptPlan(example.with("name" to JsonPrimitive("..")).toString(), "made-test"))
    }
}
