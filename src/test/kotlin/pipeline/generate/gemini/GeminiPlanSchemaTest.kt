package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The schema the layout writer sends: the plan's schema in the provider's spelling, without the array bounds that raise
 * its complexity.
 */
class GeminiPlanSchemaTest {
    private fun nodes(element: JsonElement): List<JsonObject> = when (element) {
        is JsonObject -> listOf(element) + element.values.flatMap { nodes(it) }
        is JsonArray -> element.flatMap { nodes(it) }
        else -> emptyList()
    }

    /**
     * The same removal written another way: every key called minItems or maxItems, at any depth (the plan has no field
     * called either).
     */
    private fun withoutBounds(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(
            element.filterKeys { it != "minItems" && it != "maxItems" }.mapValues { withoutBounds(it.value) }
        )
        is JsonArray -> JsonArray(element.map { withoutBounds(it) })
        else -> element
    }

    @Test
    fun `no array in the schema that is sent has a minimum or a maximum of items, and the schema that has them is the control`() {
        val spelled = geminiSchema(planSchema)
        assertTrue(
            nodes(spelled).count { "maxItems" in it } > 0,
            "the schema in the provider's spelling still has the bounds"
        )
        assertTrue(nodes(spelled).count { "minItems" in it } > 0)
        val sent = geminiPlanSchema()
        assertEquals(emptyList(), nodes(sent).filter { "minItems" in it || "maxItems" in it })
        assertFalse("minItems" in sent.toString() || "maxItems" in sent.toString())
    }

    @Test
    fun `everything else in the schema that is sent is what the provider's spelling of the plan's schema holds`() {
        assertEquals(withoutBounds(geminiSchema(planSchema)), geminiPlanSchema())
        // The arrays are still arrays of their items, and the same number of nodes remain.
        assertEquals(nodes(geminiSchema(planSchema)).size, nodes(geminiPlanSchema()).size)
        val panels = geminiPlanSchema()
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
            .getValue("panels")
            .jsonObject
        assertEquals(setOf("type", "items"), panels.keys)
        assertEquals("array", (panels.getValue("type") as JsonPrimitive).content)
    }

    @Test
    fun `the plan's own schema keeps its bounds, which the plan's tests read`() {
        val before = planSchema.toString()
        geminiPlanSchema()
        assertEquals(before, planSchema.toString())
        assertTrue("\"maxItems\":6" in planSchema.toString())
        assertTrue("\"minItems\":0" in planSchema.toString())
    }

    @Test
    fun `the bounds go from a schema at any depth, and a field that is called like one stays`() {
        val schema = Json.parseToJsonElement(
            """{"type":"object","properties":{"maxItems":{"type":"integer"},"list":{"type":"array","minItems":0,"maxItems":4,"items":{"type":"array","maxItems":2,"items":{"type":"string"}}}},"required":["maxItems","list"]}"""
        ).jsonObject
        val expected = Json.parseToJsonElement(
            """{"type":"object","properties":{"maxItems":{"type":"integer"},"list":{"type":"array","items":{"type":"array","items":{"type":"string"}}}},"required":["maxItems","list"]}"""
        ).jsonObject
        assertEquals(expected, withoutItemBounds(schema))
        assertEquals(
            buildJsonObject { put("type", "array") },
            withoutItemBounds(buildJsonObject { put("type", "array"); put("maxItems", 3) })
        )
    }
}
