package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * [schema] in the spelling the Gemini API takes: it has no nullable keyword and says that a value may be null with a
 * type array, so {"type":"object","nullable":true} becomes {"type":["object","null"]}. Everything else (lower-case type
 * names, properties, required, enum, items, minItems, maxItems) is spelled as the API spells it already, and is passed
 * on as it is. The structured-output page named in GeminiClient.kt says so.
 */
internal fun geminiSchema(schema: JsonObject): JsonObject = convert(schema) as JsonObject

/**
 * [geminiSchema] of the plan's schema with the array bounds (minItems and maxItems) taken out. The structured-output
 * page says that each bound duplicates the item's schema once for every counted position and so adds to the complexity
 * the provider limits (see GeminiClient.kt for the page); the bound on the panels is checked by the plan's rules and
 * stated in the prompt already, so the schema need not carry it. [planSchema] itself is unchanged.
 */
internal fun geminiPlanSchema(): JsonObject = withoutItemBounds(geminiSchema(planSchema))

/**
 * [schema] without minItems and maxItems on any node; a field of an object that is itself called that is a field, not
 * the keyword, and stays.
 */
internal fun withoutItemBounds(schema: JsonObject): JsonObject = dropBounds(schema) as JsonObject

private fun dropBounds(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> buildJsonObject {
        for ((key, value) in element) {
            when (key) {
                "minItems", "maxItems" -> {}
                "properties" if value is JsonObject -> put(key, JsonObject(value.mapValues { dropBounds(it.value) }))
                else -> put(key, dropBounds(value))
            }
        }
    }
    is JsonArray -> JsonArray(element.map { dropBounds(it) })
    else -> element
}

private fun convert(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> convertObject(element)
    is JsonArray -> JsonArray(element.map { convert(it) })
    else -> element
}

private fun convertObject(schema: JsonObject): JsonObject {
    val nullable = (schema["nullable"] as? JsonPrimitive)?.content == "true"

    return buildJsonObject {
        for ((key, value) in schema) {
            when (key) {
                "nullable" -> {}
                // "properties" maps field names to schemas, so a field that is itself called "type" or "nullable" is
                // converted, not mistaken for a keyword.
                "properties" if value is JsonObject -> put(key, JsonObject(value.mapValues { convert(it.value) }))
                "type" if nullable && value is JsonPrimitive -> {
                    put(key, JsonArray(listOf(value, JsonPrimitive("null"))))
                }
                else -> put(key, convert(value))
            }
        }
    }
}
