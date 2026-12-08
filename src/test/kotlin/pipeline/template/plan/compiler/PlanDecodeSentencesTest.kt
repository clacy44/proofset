package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Check 2, sentence by sentence: each way the text can be unfit for a plan gives one sentence that names the JSON path
 * and says what to do, and none of them names a type of the program. Built from the example plan with one thing
 * changed, named by what is wrong.
 */
class PlanDecodeSentencesTest {
    private val compact = Json.parseToJsonElement(planText(goodPlanFiles.first())).toString()

    private fun sentence(text: String): String = assertIs<PlanRefused>(decodePlan(text), text.take(60))
        .problems
        .single()

    private fun sentence(from: String, to: String): String {
        check(from in compact) { "anchor missing: $from" }
        return sentence(compact.replaceFirst(from, to))
    }

    private fun notLayout(detail: String) = "Not valid layout data: $detail."

    @Test
    fun `a key given twice is refused with the path of the key, also when one of the two is written with an escape`() {
        assertEquals(
            notLayout("the key \"name\" is given twice, at $.name"),
            sentence("\"name\":\"Split Window\"", "\"name\":\"Split Window\",\"name\":\"Other Name\"")
        )
        assertEquals(
            notLayout("the key \"name\" is given twice, at $.name"),
            sentence("\"name\":\"Split Window\"", "\"name\":\"Split Window\",\"na\\u006de\":\"Other Name\"")
        )
        assertEquals(
            notLayout("the key \"x\" is given twice, at $.layouts.skyscraper.panels[0].area.x"),
            sentence("\"area\":{\"x\":0,", "\"area\":{\"x\":0,\"x\":5,")
        )
        assertEquals(
            notLayout("the key \"type\" is given twice, at $.type"),
            sentence("\"type\":\"diagonal\"", "\"type\":\"diagonal\",\"type\":\"orbit\"")
        )
    }

    @Test
    fun `the same key in different objects is not a key given twice`() {
        assertTrue(compact.split("\"area\":").size > 3)
        assertIs<PlanOk<*>>(decodePlan(compact))
    }

    @Test
    fun `a number written as text, as null or as true or false is refused with the path of the number`() {
        assertEquals(
            notLayout("$.layouts.skyscraper.picture.zoom must be a whole number, not text"),
            sentence("\"zoom\":100", "\"zoom\":\"100\"")
        )
        assertEquals(
            notLayout("$.layouts.skyscraper.picture.zoom must be a whole number, not null"),
            sentence("\"zoom\":100", "\"zoom\":null")
        )
        assertEquals(
            notLayout("$.layouts.skyscraper.picture.zoom must be a whole number, not true or false"),
            sentence("\"zoom\":100", "\"zoom\":true")
        )
        assertEquals(
            notLayout("$.layouts.skyscraper.panels[0].area.x must be a whole number, not text"),
            sentence("\"area\":{\"x\":0,", "\"area\":{\"x\":\"0\",")
        )
    }

    @Test
    fun `a true or false written as text or as a number is refused`() {
        assertEquals(
            notLayout("$.layouts.skyscraper.panels[0].overPicture must be true or false, not text"),
            sentence("\"overPicture\":false", "\"overPicture\":\"false\"")
        )
        assertEquals(
            notLayout("$.layouts.skyscraper.panels[0].overPicture must be true or false, not a number"),
            sentence("\"overPicture\":false", "\"overPicture\":0")
        )
    }

    @Test
    fun `a whole number with an exponent, a fraction, a leading zero or a plus sign is refused, and one past the range of an int is refused`() {
        val digits = "write a whole number in digits only, with no fraction, exponent, plus sign or leading zero"
        for (value in listOf("1e2", "1E2", "5.0", "0100", "+100", "-0100", "1.5")) {
            assertEquals(
                notLayout("$.layouts.skyscraper.picture.zoom is \"$value\"; $digits"),
                sentence("\"zoom\":100", "\"zoom\":$value"),
                value
            )
        }
        for (value in listOf("2147483648", "-2147483649", "9".repeat(400))) {
            assertEquals(
                notLayout("$.layouts.skyscraper.picture.zoom is outside the range of a whole number"),
                sentence("\"zoom\":100", "\"zoom\":$value"),
                value.take(12)
            )
        }
        assertIs<PlanOk<*>>(decodePlan(compact.replaceFirst("\"zoom\":100", "\"zoom\":-0")))
    }

    @Test
    fun `a number or a name where text goes is refused`() {
        assertEquals(
            notLayout("$.name must be text, not a number"),
            sentence("\"name\":\"Split Window\"", "\"name\":5")
        )
        assertEquals(notLayout("$.name must be text, not null"), sentence("\"name\":\"Split Window\"", "\"name\":null"))
        assertEquals(notLayout("$.idea must be text, not a list"), sentence("\"idea\":\"A picture window on one side, a color panel with the words on the other, an accent edge between.\"", "\"idea\":[]"))
    }

    @Test
    fun `a word outside its list names the words that are allowed`() {
        assertEquals(notLayout("$.type is \"Diagonal\", which is not one of: diagonal, orbit, arch, fullbleed"), sentence("\"type\":\"diagonal\"", "\"type\":\"Diagonal\""))
        assertEquals(notLayout("$.type must be one of the words diagonal, orbit, arch, fullbleed, not a number"), sentence("\"type\":\"diagonal\"", "\"type\":3"))
        assertEquals(
            notLayout("$.layouts.skyscraper.background is \"#FF0000\", which is not one of: primary, secondary, accent, surface, ink"),
            sentence("\"background\":\"surface\"", "\"background\":\"#FF0000\"")
        )
    }

    @Test
    fun `an unknown key and a missing key name the object and the keys it has`() {
        assertEquals(notLayout("the top level has the key \"nome\", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners"), sentence("\"name\":\"Split Window\"", "\"nome\":\"Split Window\""))
        assertEquals(notLayout("the top level is missing the key \"name\""), sentence("\"name\":\"Split Window\",", ""))
        assertEquals(
            notLayout("$.layouts.skyscraper has the key \"notes\", which is not one of: background, panels, picture, text, button, legal, logo, badge"),
            sentence("\"background\":\"surface\"", "\"notes\":1,\"background\":\"surface\"")
        )
        assertEquals(notLayout("$.layouts.skyscraper is missing the key \"picture\"; write null when there is none"), sentence(",\"picture\":{\"area\":{\"x\":0,\"y\":0,\"w\":12,\"h\":5},\"mask\":\"none\",\"focus\":\"center\",\"zoom\":100}", ""))
    }

    @Test
    fun `a list where an object goes and an object where a list goes are refused`() {
        val tree = Json.parseToJsonElement(compact) as JsonObject
        val skyscraper = (tree.getValue("layouts") as JsonObject).getValue("skyscraper") as JsonObject
        fun inSkyscraper(change: Pair<String, JsonElement>): String =
            sentence(JsonObject(tree + ("layouts" to JsonObject((tree.getValue("layouts") as JsonObject) + ("skyscraper" to JsonObject(skyscraper + change))))).toString())
        assertEquals(notLayout("$.layouts.skyscraper.panels must be a list, not an object"), inSkyscraper("panels" to JsonObject(emptyMap())))
        assertEquals(notLayout("$.layouts.skyscraper.picture must be an object, not a list"), inSkyscraper("picture" to JsonArray(emptyList())))
        assertEquals(notLayout("$.layouts.skyscraper.text.area must be an object, not text"), inSkyscraper("text" to JsonObject((skyscraper.getValue("text") as JsonObject) + ("area" to JsonPrimitive("0,5,12,4")))))
    }

    @Test
    fun `text that is not JSON gives the place where it goes wrong, and an answer that is not an object is refused`() {
        assertTrue(Regex("Not valid layout data: the text is not JSON that can be read; it goes wrong at character [0-9]+\\.").matches(sentence("{\"name\": \"x\"\"x\"}")), sentence("{\"name\": \"x\"\"x\"}"))
        assertEquals(notLayout("the text is not JSON that can be read"), sentence(""))
        assertEquals(notLayout("the top level must be an object, not a list"), sentence("[]"))
        assertEquals(notLayout("the top level must be an object, not null"), sentence("null"))
        assertEquals(notLayout("the top level must be an object, not a number"), sentence("42"))
    }

    @Test
    fun `nesting past sixteen levels is refused by a scan that needs no stack, whatever the shape`() {
        assertEquals(
            notLayout("the text is nested more than 16 levels deep, at character 16"),
            sentence("[".repeat(11_000) + "]".repeat(11_000))
        )
        assertEquals(
            notLayout("the text is nested more than 16 levels deep, at character 80"),
            sentence("{\"a\":".repeat(23_000 / 5))
        )
        assertEquals(
            notLayout("the text is nested more than 16 levels deep, at character 20"),
            sentence("{\"x\":" + "[".repeat(11_000))
        )
    }

    @Test
    fun `a word from the answer is cut and has no control character when a sentence repeats it`() {
        val long = sentence("\"type\":\"diagonal\"", "\"type\":\"" + "x".repeat(200) + "\"")
        assertEquals(
            notLayout("$.type is \"" + "x".repeat(21) + "...\", which is not one of: diagonal, orbit, arch, fullbleed"),
            long
        )
        val control = sentence("\"name\":\"Split Window\"", "\"na\\nme\":\"Split Window\"")
        assertEquals(notLayout("the top level has the key \"name\", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners"), control)
    }

    @Test
    fun `no sentence names a type of the program, and an answer cut anywhere never makes the reader throw`() {
        val cases = mutableListOf<String>()
        for (cut in 0 until compact.length step 11) cases += compact.take(cut)
        cases += listOf("\"zoom\":\"100\"", "\"zoom\":1e2").map { compact.replaceFirst("\"zoom\":100", it) }
        cases += compact.replaceFirst("\"type\":\"diagonal\"", "\"type\":\"Diagonal\"")
        for (text in cases) {
            val result = decodePlan(text)
            if (result is PlanRefused) for (problem in result.problems) {
                assertTrue(problem.startsWith("Not valid layout data: "), problem)
                assertTrue(problem.length < 400 && '\n' !in problem, problem)
                for (internal in listOf("io.github", "kotlinx", "PlanType", "LayoutPlan", "Exception", "serial", "element with name", "at path")) assertTrue(internal !in problem, problem)
            }
        }
    }
}
