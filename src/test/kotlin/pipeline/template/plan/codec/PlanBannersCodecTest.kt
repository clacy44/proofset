package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerButton
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.FamilyDecor
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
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

/** The plan's optional "banners" key (PlanBanners): how it is written, read, refused and described to the model. */
class PlanBannersCodecTest {
    private val rule = Panel(PanelShape.RULE, Area(10, 0, 1, 12), Role.ACCENT, 100, false)
    private val dots = Panel(PanelShape.DOTS, Area(0, 8, 4, 4), Role.SECONDARY, 60, false)
    private val plain = BannerDevices(listOf(rule))
    private val full = BannerDevices(listOf(rule, dots), FamilyDecor.DROP, BannerButton.PLAN, BannerBadge.PILL)

    private fun read(text: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text), text).value

    private fun refusal(text: String): List<String> = assertIs<PlanResult.Refused>(decodePlan(text), text).problems

    /** The example plan as a JSON tree with [banners] set at the top, written as the model would write it. */
    private fun withBanners(banners: String): String {
        val tree = Json.parseToJsonElement(encodePlan(basePlan)).jsonObject
        return JsonObject(tree + ("banners" to Json.parseToJsonElement(banners))).toString()
    }

    @Test
    fun `a plan with no banners writes no banners key, in its stored text and in its compact text, and reads back to the same plan`() {
        assertEquals(null, basePlan.banners)
        assertFalse("banners" in encodePlan(basePlan))
        assertFalse("banners" in compactPlanText(basePlan))
        assertEquals(basePlan, read(encodePlan(basePlan)))
    }

    @Test
    fun `a plan with banners reads back to the same plan from its stored text and from its compact text, and the choices left at their defaults are not written`() {
        for (banners in listOf(PlanBanners(wide = plain), PlanBanners(strip = plain), PlanBanners(plain, full), PlanBanners(wide = full))) {
            val plan = basePlan.copy(banners = banners)
            assertEquals(plan, read(encodePlan(plan)))
            assertEquals(plan, read(compactPlanText(plan)))
        }
        val text = encodePlan(basePlan.copy(banners = PlanBanners(wide = plain))).replace(Regex("\\s"), "")
        assertTrue("\"banners\":{\"wide\":{\"panels\":[{" in text, text)
        assertFalse(
            "familyDecor" in text || "\"button\"" in text.substringAfter("\"banners\""),
            "a choice at its default is not written: $text"
        )
        val all = encodePlan(basePlan.copy(banners = PlanBanners(wide = full))).replace(Regex("\\s"), "")
        assertTrue("\"familyDecor\":\"drop\",\"button\":\"plan\",\"badge\":\"pill\"" in all, all)
        assertFalse("strip" in text.substringAfter("\"banners\""), "a shape left out is not written")
    }

    @Test
    fun `a banner shape may be read with only its panels, and the three choices then read as keep, family and family`() {
        val plan = read(withBanners("""{"wide":{"panels":[{"shape":"rule","area":{"x":10,"y":0,"w":1,"h":12},"color":"accent","opacity":100,"overPicture":false}]}}"""))
        assertEquals(plain, plan.banners?.wide)
        assertEquals(null, plan.banners?.strip)
        assertEquals(PlanBanners(), read(withBanners("{}")).banners)
    }

    @Test
    fun `an unknown key, a missing panels key, a word that is not one of the words and a null are refused with sentences that name the object and what it may hold`() {
        val panel = """{"shape":"rule","area":{"x":10,"y":0,"w":1,"h":12},"color":"accent","opacity":100,"overPicture":false}"""
        val unknown = refusal(withBanners("""{"wide":{"panels":[$panel],"look":"loud"}}"""))
        assertTrue(
            unknown.single().contains("look") && unknown.single().contains("panels, familyDecor, button, badge"),
            unknown.toString()
        )
        val missing = refusal(withBanners("""{"strip":{"familyDecor":"drop"}}"""))
        assertTrue(missing.single().contains("panels"), missing.toString())
        val word = refusal(withBanners("""{"wide":{"panels":[$panel],"badge":"star"}}"""))
        assertTrue(word.single().contains("star") && word.single().contains("family, none, pill"), word.toString())
        val button = refusal(withBanners("""{"wide":{"panels":[$panel],"button":"loud"}}"""))
        assertTrue(button.single().contains("family, plan"), button.toString())
        val decor = refusal(withBanners("""{"wide":{"panels":[$panel],"familyDecor":null}}"""))
        assertTrue(decor.single().contains("keep, drop"), decor.toString())
        val extra = refusal(withBanners("""{"tall":{"panels":[$panel]}}"""))
        assertTrue(extra.single().contains("tall") && extra.single().contains("wide, strip"), extra.toString())
    }

    @Test
    fun `the schema lists banners as a property of the plan that is not required, with its two shapes, their words and at most four panels for each`() {
        val properties = planSchema.getValue("properties").jsonObject
        assertEquals(
            listOf("name", "idea", "type", "layouts", "headlineAccent", "typeSet", "banners"),
            properties.keys.toList()
        )
        assertFalse(planSchema.getValue("required").jsonArray.any { it.jsonPrimitive.content == "banners" })
        val banners = properties.getValue("banners").jsonObject
        assertEquals(listOf("wide", "strip"), banners.getValue("properties").jsonObject.keys.toList())
        for (shape in listOf("wide", "strip")) {
            val devices = banners.getValue("properties").jsonObject.getValue(shape).jsonObject
            assertEquals(
                listOf("panels", "familyDecor", "button", "badge"),
                devices.getValue("properties").jsonObject.keys.toList(),
                shape
            )
            assertEquals(
                listOf("panels"),
                devices.getValue("required").jsonArray.map { it.jsonPrimitive.content },
                shape
            )
            assertEquals(
                4,
                devices
                    .getValue("properties")
                    .jsonObject
                    .getValue("panels")
                    .jsonObject["maxItems"]
                    ?.jsonPrimitive
                    ?.content
                    ?.toInt(),
                shape
            )
            fun words(key: String) = devices
                .getValue("properties")
                .jsonObject
                .getValue(key)
                .jsonObject
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
            assertEquals(listOf("keep", "drop"), words("familyDecor"))
            assertEquals(listOf("family", "plan"), words("button"))
            assertEquals(listOf("family", "none", "pill"), words("badge"))
        }
        assertTrue("banners" in geminiPlanSchema().getValue("properties").jsonObject)
        assertFalse(geminiPlanSchema().getValue("required").jsonArray.any { it.jsonPrimitive.content == "banners" })
        // The panels of a shape of the plan still hold six at most.
        val shapePanels = properties
            .getValue("layouts")
            .jsonObject
            .getValue("properties")
            .jsonObject
            .getValue("square")
            .jsonObject
            .getValue("properties")
            .jsonObject
            .getValue("panels")
            .jsonObject
        assertEquals(6, shapePanels["maxItems"]?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun `the compact text puts banners after the type set, and the prompt line for the key is one sentence between the type set and the layouts`() {
        val compact = compactPlanText(basePlan.copy(banners = PlanBanners(wide = plain)))
        assertTrue(compact.contains(",\"banners\":{\"wide\":"), compact)
        val lines = planSystemPrompt().lines()
        val at = lines.indexOfFirst { it.startsWith("banners: ") }
        assertTrue(at > 0 && lines[at - 1].startsWith("typeSet: ") && lines[at + 1].startsWith("layouts: "))
        // At most three short sentences, each ending in a full stop.
        assertTrue(lines[at].count { it == '.' } <= 3 && lines[at].length < 160, lines[at])
    }
}
