package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castSchema
import kotlinx.serialization.json.JsonObject

/**
 * [castSchema], the schema of the answer of a cast, in the spelling the Gemini API takes ([geminiSchema]) with the array
 * bounds taken out ([withoutItemBounds]). Nothing in a cast is null, so no list of words is given a null word.
 */
internal fun geminiCastSchema(): JsonObject = withoutItemBounds(geminiSchema(castSchema))
