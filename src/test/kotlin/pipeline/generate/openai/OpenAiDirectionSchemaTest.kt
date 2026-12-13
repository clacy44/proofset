package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.template.plan.direct.codec.directionSchema
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The schema the layout writer sends to OpenAI when it asks for an art direction: the direction's schema in the strict form. */
class OpenAiDirectionSchemaTest {
    private val schema = openAiDirectionSchema()

    private fun nodes(element: JsonElement): List<JsonObject> = when (element) {
        is JsonObject -> listOf(element) + element.values.flatMap { nodes(it) }
        is JsonArray -> element.flatMap { nodes(it) }
        else -> emptyList()
    }

    private val digestOfPlanSchema = "5bb7cd1f27b1de414ab83c61146576874e1c9937a17151f74ee249d6f29df6d1"

    @Test
    fun `the direction's schema in the strict form lists every key as required, ends a nullable word list with null and has no bound`() {
        assertEquals(openAiStrictSchema(directionSchema), schema)
        val objects = nodes(schema).filter { it["properties"] != null }
        assertTrue(objects.isNotEmpty())

        for (node in objects) {
            val required = node.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet()
            assertEquals(node.getValue("properties").jsonObject.keys, required)
            assertEquals(JsonPrimitive(false), node["additionalProperties"])
        }

        val nullableWords = nodes(directionSchema).filter { it["nullable"] != null && it["enum"] != null }
        assertTrue(nullableWords.isNotEmpty())
        val listed = nodes(schema).filter { (it["type"] as? JsonArray)?.contains(JsonPrimitive("null")) == true && it["enum"] != null }
        assertEquals(nullableWords.size, listed.size)

        for (node in listed)
            assertEquals(JsonNull, node.getValue("enum").jsonArray.last())

        assertFalse("minItems" in schema.toString() || "maxItems" in schema.toString() || "nullable" in schema.toString())
    }

    @Test
    fun `the plan's schema is what it was, byte for byte, and is not the direction's`() {
        assertEquals(digestOfPlanSchema, sha256Hex(openAiPlanSchema().toString().toByteArray()))
        assertFalse(openAiPlanSchema() == schema)
    }
}
