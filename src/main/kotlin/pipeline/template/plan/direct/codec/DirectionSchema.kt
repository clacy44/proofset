package io.github.clacy44.creative.pipeline.template.plan.direct.codec

import io.github.clacy44.creative.pipeline.template.plan.codec.schemaOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.JsonObject

/**
 * The JSON schema of the answer a model writes when it art-directs a design (a name, an idea and the direction), for a
 * provider that can be asked to answer to one. It is walked off the answer's own types by the walk that [planSchema]
 * uses (PlanSchema.kt), so the keys, the words and the nesting cannot drift from what [decodeDirected] accepts. It uses
 * only type, properties, required, enum, items, minItems, maxItems and nullable; the ranges of the numbers are left to
 * the rules (DirectionRules.kt), so a request does not depend on keywords a provider may not take. required names the
 * keys the reader requires; a key with a default is a property but not required, and a value that may be null says so
 * with nullable. The riders are limited to [MAX_RIDERS].
 */
val directionSchema: JsonObject by lazy { schemaOf(DirectedAnswer.serializer().descriptor, ::directionListLimit) }

/** [directionSchema] as the text of a request. */
val directionSchemaText: String by lazy { directionSchema.toString() }

/** The most items the list property [name] of [parent] may hold in a direction: [MAX_RIDERS] riders. */
private fun directionListLimit(parent: SerialDescriptor, name: String): Int? = if (name == "riders") MAX_RIDERS else null
