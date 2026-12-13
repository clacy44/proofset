package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * [planSchema] in the form OpenAI's strict structured output takes (https://developers.openai.com/api/docs/guides/structured-outputs):
 * every object lists all of its properties in required and says additionalProperties is false; a value that may be null
 * says so with a type array, so {"type":"object","nullable":true} becomes {"type":["object","null"]}; and the array
 * bounds (minItems and maxItems) are taken out, as the Gemini schema leaves them out, because the bound on the panels is
 * checked by the plan's rules and stated in the prompt. A property the plan may leave out (headlineAccent, typeSet and,
 * inside banners, the look of a shape's devices) is a word with a default, so here it is required, and the model writes
 * the default word; the strict reading of the plan accepts it. [planSchema] itself is unchanged.
 */
internal fun openAiPlanSchema(): JsonObject = openAiStrictSchema(planSchema)

/**
 * [schema], any schema of the form [planSchema] has, in the form OpenAI's strict structured output takes, as
 * [openAiPlanSchema] gives it for the plan. A list of words that may be null ends with null as well, so that the model
 * can choose null and the strict reading of the answer accepts it.
 */
internal fun openAiStrictSchema(schema: JsonObject): JsonObject = strict(schema) as JsonObject

private fun strict(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> strictObject(element)
    is JsonArray -> JsonArray(element.map { strict(it) })
    else -> element
}

private fun strictObject(schema: JsonObject): JsonObject {
    val nullable = (schema["nullable"] as? JsonPrimitive)?.content == "true"

    return buildJsonObject {
        for ((key, value) in schema) {
            when (key) {
                "nullable", "minItems", "maxItems" -> {}
                "required" -> put(key, requiredOf(schema))
                // "properties" maps field names to schemas, so a field that is itself called "type" or "nullable" is
                // converted, not mistaken for a keyword.
                "properties" if value is JsonObject -> put(key, JsonObject(value.mapValues { strict(it.value) }))
                "type" if nullable && value is JsonPrimitive -> put(key, JsonArray(listOf(value, JsonPrimitive("null"))))
                "enum" if nullable && value is JsonArray -> put(key, JsonArray(value + JsonNull))
                else -> put(key, strict(value))
            }
        }

        if (schema["properties"] is JsonObject)
            put("additionalProperties", JsonPrimitive(false))
    }
}

/** The names of every property of [schema], in the order the schema lists them. */
private fun requiredOf(schema: JsonObject): JsonArray =
    JsonArray((schema["properties"] as? JsonObject).orEmpty().keys.map { JsonPrimitive(it) })

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
