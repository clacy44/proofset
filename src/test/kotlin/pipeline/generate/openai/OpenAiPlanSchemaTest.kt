package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The plan's schema in the strict form OpenAI takes, checked against the plan's own schema and its own reader. */
class OpenAiPlanSchemaTest {
    private val schema = openAiPlanSchema()

    /** The plan a recorded Gemini answer holds, as the text the model wrote. */
    private fun resource(name: String): String {
        val recorded = (javaClass.getResourceAsStream("/layout-answers/$name.json") ?: error("no recorded answer $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }

        return Json.parseToJsonElement(recorded).jsonObject.getValue("steps").jsonArray.first().jsonObject
            .getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
    }

    /** Every node of [element], the root first. */
    private fun nodes(element: JsonElement): List<JsonElement> = listOf(element) + when (element) {
        is JsonObject -> element.values.flatMap { nodes(it) }
        is JsonArray -> element.flatMap { nodes(it) }
        else -> emptyList()
    }

    /** The schema nodes only: the root and what lies under properties and items. */
    private fun schemaNodes(node: JsonObject): List<JsonObject> = listOf(node) +
        (node["properties"] as? JsonObject).orEmptyObject().values.flatMap { schemaNodes(it.jsonObject) } +
        listOfNotNull(node["items"] as? JsonObject).flatMap { schemaNodes(it) }

    private fun JsonObject?.orEmptyObject(): JsonObject = this ?: JsonObject(emptyMap())

    @Test
    fun `every object lists all of its properties as required and takes no others`() {
        val objects = schemaNodes(schema).filter { it["properties"] != null }
        assertTrue(objects.size > 10, "the plan has many objects")
        objects.forEach { node ->
            assertEquals(node.getValue("properties").jsonObject.keys, node.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
            assertEquals(JsonPrimitive(false), node["additionalProperties"])
        }
    }

    @Test
    fun `no node uses a keyword the strict form lacks - no nullable, no item bounds`() {
        val keys = nodes(schema).filterIsInstance<JsonObject>().flatMap { it.keys }
        listOf("nullable", "minItems", "maxItems").forEach { assertTrue(it !in keys, it) }
    }

    @Test
    fun `a value that may be null says so with a type array`() {
        val banners = schema.getValue("properties").jsonObject.getValue("banners").jsonObject
        assertEquals(JsonArray(listOf(JsonPrimitive("object"), JsonPrimitive("null"))), banners["type"])
        assertEquals(
            JsonArray(listOf(JsonPrimitive("object"), JsonPrimitive("null"))),
            schema.getValue("properties").jsonObject.getValue("layouts").jsonObject.getValue("properties").jsonObject
                .getValue("tall").jsonObject.getValue("properties").jsonObject.getValue("picture").jsonObject["type"]
        )
    }

    @Test
    fun `it holds the same properties as the plan's own schema, with the words of the keys that may be left out`() {
        val own = nodes(planSchema).filterIsInstance<JsonObject>().mapNotNull { it["properties"] as? JsonObject }.flatMap { it.keys }.toSet()
        val strict = nodes(schema).filterIsInstance<JsonObject>().mapNotNull { it["properties"] as? JsonObject }.flatMap { it.keys }.toSet()
        assertEquals(own, strict)
        listOf("headlineAccent", "typeSet").forEach { key ->
            assertTrue(key in schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }, key)
            assertTrue(schema.getValue("properties").jsonObject.getValue(key).jsonObject.getValue("enum").jsonArray.isNotEmpty())
        }
    }

    @Test
    fun `the keys the plan may leave out and not write as null are the ones this test knows a default for`() {
        val optional = nodes(planSchema).filterIsInstance<JsonObject>().filter { it["properties"] != null }.flatMap { node ->
            val required = node.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet()
            node.getValue("properties").jsonObject.filter { (name, child) -> name !in required && child.jsonObject["nullable"] == null }.keys
        }.toSet()
        assertEquals(defaults.keys, optional)
    }

    @Test
    fun `a recorded plan with every key written, the optional ones as their default words, is read as the same plan`() {
        val text = resource("good-arch-golden")
        val plan = assertIs<PlanResult.Ok<*>>(decodePlan(text)).value
        val written = Json.parseToJsonElement(text).jsonObject
        val full = fill(written, schema)
        val again = assertIs<PlanResult.Ok<*>>(decodePlan(full.toString())).value
        assertEquals(plan, again)
    }

    /** [value] with every property the strict [node] requires and [value] lacks written: null where it may be null, else the first word of the enum. */
    private fun fill(value: JsonElement, node: JsonObject): JsonElement = when {
        value is JsonObject && node["properties"] != null -> {
            val properties = node.getValue("properties").jsonObject
            JsonObject(properties.mapValues { (name, child) -> value[name]?.let { fill(it, child.jsonObject) } ?: absent(name, child.jsonObject) })
        }
        value is JsonArray && node["items"] != null -> JsonArray(value.map { fill(it, node.getValue("items").jsonObject) })
        else -> value
    }

    private fun absent(name: String, node: JsonObject): JsonElement {
        val type = node["type"]
        val nullable = type is JsonArray && JsonPrimitive("null") in type

        return when {
            nullable -> JsonNull
            else -> defaults[name] ?: error("no default for the key $name")
        }
    }

    /** What a key that may be left out reads as when it is (LayoutPlan.kt, PlanBanners.kt, Picture.kt, Button.kt). */
    private val defaults = mapOf(
        "headlineAccent" to JsonPrimitive("none"),
        "typeSet" to JsonPrimitive("classic"),
        "familyDecor" to JsonPrimitive("keep"),
        "button" to JsonPrimitive("family"),
        "badge" to JsonPrimitive("family"),
        "tone" to JsonPrimitive("none"),
        "straddle" to JsonPrimitive(false),
        "angle" to JsonPrimitive(18)
    )
}
