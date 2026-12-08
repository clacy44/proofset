package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.AccentLine
import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.template.AccentSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.decodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.UnderColor
import io.github.clacy44.creative.pipeline.template.plan.brand
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import io.github.clacy44.creative.pipeline.template.plan.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.examplePlanText
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.underArea
import io.github.clacy44.creative.pipeline.template.plan.word
import io.github.clacy44.creative.studio.run.planDigest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The plan's one optional word, the headline accent: how it is read, written, asked for in the schema and compiled. */
class PlanAccentTest {
    private fun plan(text: String): LayoutPlan = (decodePlan(text) as PlanOk).value

    private fun withKey(text: String, value: String): String =
        Json.encodeToString(
            JsonObject.serializer(),
            JsonObject(Json.parseToJsonElement(text).jsonObject + ("headlineAccent" to JsonPrimitive(value)))
        )

    /**
     * Every plan the tests keep on file, as plan text: the example plan, the plan files and the answers recorded from a
     * real provider.
     */
    private fun plansOnFile(): List<Pair<String, String>> {
        val files = listOf(Path.of("src/main/resources/layouts/example-plan.json")) +
            Files.list(Path.of("src/test/resources/layout-plans")).use { s -> s
                .filter { it.toString().endsWith(".json") }
                .sorted()
                .toList() } +
            Files.list(Path.of("src/test/resources/layout-answers")).use { s -> s
                .filter { it.fileName.toString().startsWith("real-") }
                .sorted()
                .toList() }
        return files.map { file ->
            val text = Files.readString(file)
            file.toString().replace('\\', '/') to
                if ("layout-answers" in file.toString()) Json.parseToJsonElement(text).jsonObject.getValue("answer").jsonPrimitive.content else text
        }
    }

    @Test
    fun `a plan without the key reads as none, and its stored text, its compact text and the example's text carry no key`() {
        val onFile = plansOnFile()
        assertTrue(onFile.size >= 15, "plans found: " + onFile.size)
        for ((file, text) in onFile) {
            val read = plan(text)
            assertEquals(HeadlineAccent.NONE, read.headlineAccent, file)
            assertFalse("headlineAccent" in encodePlan(read), file)
            assertFalse("headlineAccent" in compactPlanText(read), file)
            assertEquals(read, plan(compactPlanText(read)), file)
        }
        assertEquals(HeadlineAccent.NONE, plan(examplePlanText).headlineAccent)
        assertFalse("headlineAccent" in examplePlanText)
    }

    @Test
    fun `a plan that asks for the first or the last line reads back to the same plan from its stored and its compact text`() {
        for ((word, accent) in listOf("firstLine" to HeadlineAccent.FIRST_LINE, "lastLine" to HeadlineAccent.LAST_LINE)) {
            val read = plan(withKey(examplePlanText, word))
            assertEquals(accent, read.headlineAccent)
            assertEquals(read, plan(encodePlan(read)))
            assertEquals(read, plan(compactPlanText(read)))
            assertTrue("\"headlineAccent\":\"" + word + "\"" in encodePlan(read).replace(Regex("\\s"), ""))
            assertTrue(
                compactPlanText(read).trimEnd().endsWith(",\"headlineAccent\":\"" + word + "\"}"),
                "the compact text ends with the key"
            )
        }
        assertEquals(HeadlineAccent.NONE, plan(withKey(examplePlanText, "none")).headlineAccent)
        assertFalse("headlineAccent" in encodePlan(plan(withKey(examplePlanText, "none"))))
    }

    @Test
    fun `a word that is not one of the three, a null and a number are refused with the sentences that name the three words`() {
        fun refusal(raw: String): List<String> {
            val tree = Json.parseToJsonElement(examplePlanText).jsonObject + ("headlineAccent" to Json.parseToJsonElement(raw))
            return (decodePlan(Json.encodeToString(JsonObject.serializer(), JsonObject(tree))) as PlanRefused).problems
        }
        assertEquals(listOf("Not valid layout data: $.headlineAccent is \"middle\", which is not one of: none, firstLine, lastLine."), refusal("\"middle\""))
        assertEquals(listOf("Not valid layout data: $.headlineAccent must be one of the words none, firstLine, lastLine, not null."), refusal("null"))
        assertEquals(listOf("Not valid layout data: $.headlineAccent must be one of the words none, firstLine, lastLine, not a number."), refusal("3"))
    }

    private fun optionalPaths(descriptor: SerialDescriptor, path: String): List<String> = when (descriptor.kind) {
        StructureKind.CLASS -> (0 until descriptor.elementsCount).flatMap { i ->
            val at = path + "." + descriptor.getElementName(i)
            (if (descriptor.isElementOptional(i)) listOf(at) else emptyList()) + optionalPaths(descriptor.getElementDescriptor(i), at)
        }
        StructureKind.LIST -> optionalPaths(descriptor.getElementDescriptor(0), "$path[]")
        else -> emptyList()
    }

    @Test
    fun `the only keys anywhere in a plan that may be left out are the tone of each picture, the straddle of each button, the headline accent, the type set and the banners with their three choices, and the digest of the example plan is the one it had before`() {
        assertEquals(
            planShapes.flatMap { listOf("$.layouts." + it.word + ".picture.tone", "$.layouts." + it.word + ".button.straddle") } + listOf("$.headlineAccent", "$.typeSet", "$.banners") +
                listOf("wide", "strip").flatMap { shape -> listOf("$.banners.$shape") + listOf("familyDecor", "button", "badge").map { "$.banners.$shape.$it" } },
            optionalPaths(LayoutPlan.serializer().descriptor, "$")
        )
        assertEquals("de0bbdb62830e1a2f543c1432bf9b84b84847b520fd59ff8d35531bd2fe43769", planDigest(examplePlan))
    }

    @Test
    fun `the schema lists the headline accent as a property that is not required, with its three words, and so does the schema the provider is sent`() {
        val schema = planSchema
        assertEquals(
            listOf("name", "idea", "type", "layouts", "headlineAccent", "typeSet", "banners"),
            schema.getValue("properties").jsonObject.keys.toList()
        )
        assertEquals(
            listOf("name", "idea", "type", "layouts"),
            schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
        )
        val accent = schema.getValue("properties").jsonObject.getValue("headlineAccent").jsonObject
        assertEquals(
            listOf("none", "firstLine", "lastLine"),
            accent.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("string", accent.getValue("type").jsonPrimitive.content)
        val sent = geminiPlanSchema()
        assertTrue("headlineAccent" in sent.getValue("properties").jsonObject)
        assertFalse(sent.getValue("required").jsonArray.any { it.jsonPrimitive.content == "headlineAccent" })
    }

    private fun compiled(plan: LayoutPlan): Template = (compilePlan(plan, "made-test") as PlanOk).value

    @Test
    fun `a plan that asks for an accent gives every headline of every shape an accent spec, with the ground its words sit on, and no other item one`() {
        val plans = buildList {
            listOf("diagonal", "orbit", "arch", "fullbleed").mapTo(this) { builtInPlan(it)!! }
            add(examplePlan)
        }
        for (base in plans) for ((word, line) in listOf(HeadlineAccent.LAST_LINE to AccentLine.LAST, HeadlineAccent.FIRST_LINE to AccentLine.FIRST)) {
            val asked = base.copy(headlineAccent = word)
            val template = compiled(asked)
            for ((shape, layout) in template.layouts) {
                val items = layout.stacks.flatMap { it.items }
                val headline = items.single { it.slot == "headline" }
                val expected = AccentSpec(
                    line,
                    listOf("brand:accent", "brand:secondary"),
                    groundOfWords(headline.style.color)!!
                )
                assertEquals(expected, headline.style.accent, base.name + " " + shape)
                assertTrue(
                    items.filter { it.slot != "headline" }.all { it.style.accent == null },
                    base.name + " " + shape
                )
                val shapeLayout = asked.layouts[shape]
                if (shapeLayout != null) {
                    val role = (underArea("x", "text area", shapeLayout, shapeLayout.text.area) as UnderColor).role
                    assertEquals(brand(role), expected.on, base.name + " " + shape)
                }
            }
            assertEquals(template, decodeTemplate(encodeTemplate(template)))
        }
    }

    @Test
    fun `a plan with none compiles to a template that has no accent key, and the ground of words is read back for the four colors of text`() {
        val template = compiled(examplePlan)
        assertFalse("\"accent\":" in encodeTemplate(template).replace(" ", "").replace("\"brand:accent\"", ""))
        assertTrue(template.layouts.values.all { layout -> layout.stacks.all { stack -> stack.items.all { it.style.accent == null } } })
        assertEquals("brand:primary", groundOfWords("brand:onPrimary"))
        assertEquals("brand:accent", groundOfWords("brand:onAccent"))
        assertEquals("brand:surface", groundOfWords("brand:ink"))
        assertEquals("brand:ink", groundOfWords("brand:surface"))
        assertNull(groundOfWords("#000000"))
        assertNotNull(template)
    }
}
