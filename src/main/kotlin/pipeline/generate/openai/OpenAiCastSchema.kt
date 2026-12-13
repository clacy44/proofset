package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castSchema
import kotlinx.serialization.json.JsonObject

/** [castSchema], the schema of the answer of a cast, in the form OpenAI's strict structured output takes ([openAiStrictSchema]). */
internal fun openAiCastSchema(): JsonObject = openAiStrictSchema(castSchema)
