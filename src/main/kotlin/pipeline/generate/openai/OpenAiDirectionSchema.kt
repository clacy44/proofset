package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.template.plan.direct.codec.directionSchema
import kotlinx.serialization.json.JsonObject

/**
 * [directionSchema], the schema of the answer of an art direction (a name, an idea and the direction), in the form
 * OpenAI's strict structured output takes ([openAiStrictSchema]): every key is required, so the model writes null for
 * the style, the density and the system, which the studio writes itself; a list of words that may be null ends with
 * null as well. [directionSchema] itself is unchanged.
 */
internal fun openAiDirectionSchema(): JsonObject = openAiStrictSchema(directionSchema)
