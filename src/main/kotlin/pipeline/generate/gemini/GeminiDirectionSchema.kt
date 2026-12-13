package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.template.plan.direct.codec.directionSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * [directionSchema], the schema of the answer of an art direction (a name, an idea and the direction), in the spelling
 * the Gemini API takes ([geminiSchema]) with the array bounds taken out ([withoutItemBounds]), as [geminiPlanSchema]
 * has them. A list of words that may be null ends with null as well, so that the model can choose null and the strict
 * reading of the answer accepts it. The bound of three riders is not in the schema: the prompt states it and the
 * direction's rules check it. [directionSchema] itself is unchanged.
 */
internal fun geminiDirectionSchema(): JsonObject = withoutItemBounds(geminiSchema(withNullWords(directionSchema)))

/** [schema] with null added to the end of every list of words that is marked nullable; nothing else is changed. */
private fun withNullWords(schema: JsonObject): JsonObject = nullWordsOf(schema) as JsonObject

private fun nullWordsOf(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> {
        val nullable = (element["nullable"] as? JsonPrimitive)?.content == "true"

        buildJsonObject {
            for ((key, value) in element) {
                when (key) {
                    // "properties" maps field names to schemas, so a field that is itself called "enum" is a field.
                    "properties" if value is JsonObject -> put(key, JsonObject(value.mapValues { nullWordsOf(it.value) }))
                    "enum" if nullable && value is JsonArray -> put(key, JsonArray(value + JsonNull))
                    else -> put(key, nullWordsOf(value))
                }
            }
        }
    }
    is JsonArray -> JsonArray(element.map { nullWordsOf(it) })
    else -> element
}
