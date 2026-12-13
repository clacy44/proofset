package io.github.clacy44.creative.pipeline.generate.gemini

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

/** The schema the layout writer sends when it asks for an art direction: the direction's schema in the provider's spelling. */
class GeminiDirectionSchemaTest {
    private val schema = geminiDirectionSchema()

    private fun nodes(element: JsonElement): List<JsonObject> = when (element) {
        is JsonObject -> listOf(element) + element.values.flatMap { nodes(it) }
        is JsonArray -> element.flatMap { nodes(it) }
        else -> emptyList()
    }

    private fun JsonObject.path(vararg keys: String): JsonObject =
        keys.fold(this) { node, key -> node.getValue("properties").jsonObject.getValue(key).jsonObject }

    private fun JsonObject.mayBeNull(): Boolean = (this["type"] as? JsonArray)?.contains(JsonPrimitive("null")) == true

    private val digestOfPlanSchema = "bbdc6853bdebabd3733dd6c6bbcc5d2b6455c3cd3dc6f8f3b1a2478ccf5ba8b3"

    @Test
    fun `every list of words that may be null lists null as well, and the plain spelling of the schema does not`() {
        val nullableWords = nodes(directionSchema).filter { it["nullable"] != null && it["enum"] != null }
        assertTrue(nullableWords.size >= 3, "the direction has several nullable word lists: the control for the claim below")
        val listed = nodes(schema).filter { it.mayBeNull() && it["enum"] != null }
        assertEquals(nullableWords.size, listed.size)

        for (node in listed)
            assertEquals(JsonNull, node.getValue("enum").jsonArray.last())

        for (word in listOf("style", "density")) {
            val words = schema.path("direction", word).getValue("enum").jsonArray
            assertEquals(JsonNull, words.last(), word)
            assertEquals(1, words.count { it == JsonNull }, word)
        }

        val plain = nodes(geminiSchema(directionSchema)).filter { it.mayBeNull() && it["enum"] != null }
        assertEquals(nullableWords.size, plain.size)

        for (node in plain)
            assertFalse(JsonNull in node.getValue("enum").jsonArray)
    }

    @Test
    fun `a value that may be null says so with a type array of its type and null, and no node says nullable`() {
        assertFalse("\"nullable\"" in schema.toString())
        val arrays = nodes(schema).mapNotNull { it["type"] as? JsonArray }
        assertEquals(nodes(directionSchema).count { it["nullable"] != null }, arrays.size)
        assertTrue(arrays.isNotEmpty())

        for (type in arrays) {
            assertEquals(2, type.size)
            assertEquals("null", type.last().jsonPrimitive.content)
        }

        val others = nodes(schema).mapNotNull { it["type"] }.filterIsInstance<JsonPrimitive>()
        assertTrue(others.isNotEmpty())
        assertTrue(others.all { it.content == it.content.lowercase() })
    }

    @Test
    fun `the schema has no bound on a list, and holds the words, the keys and the nodes of the direction's schema`() {
        assertTrue(nodes(directionSchema).any { "maxItems" in it }, "the direction's schema has a bound: the control")
        assertFalse("minItems" in schema.toString() || "maxItems" in schema.toString())
        assertEquals(nodes(directionSchema).size, nodes(schema).size)
        assertEquals(
            nodes(directionSchema).mapNotNull { it["enum"] },
            nodes(schema).mapNotNull { it["enum"] }.map { words -> JsonArray(words.jsonArray.filter { it != JsonNull }) }
        )
        assertEquals(directionSchema.getValue("required"), schema.getValue("required"))
        assertEquals(directionSchema.getValue("properties").jsonObject.keys, schema.getValue("properties").jsonObject.keys)
    }

    @Test
    fun `the plan's schema is what it was, byte for byte, and is not the direction's`() {
        assertEquals(digestOfPlanSchema, sha256Hex(geminiPlanSchema().toString().toByteArray()))
        assertFalse(geminiPlanSchema() == schema)
        assertFalse("\"direction\"" in geminiPlanSchema().getValue("properties").jsonObject.keys)
    }
}
