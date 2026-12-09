package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.MAX_BANNER_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The JSON schema of a layout plan, for a provider that can be asked to answer to one. It is read off the plan's own
 * types, so the keys, the words and the nesting cannot drift from what [decodePlan] accepts. It uses only type,
 * properties, required, enum, items, minItems, maxItems and nullable; the ranges of the numbers are left to
 * [checkPlan], so a request does not depend on keywords a provider may not take. required names the keys the reader
 * requires (PlanStrict.kt); a key with a default is a property but not required. Type names are written in lower case;
 * a provider that wants them in capitals changes them on the way out.
 */
val planSchema: JsonObject by lazy { schemaOf(LayoutPlan.serializer().descriptor) }

/** [planSchema] as the text of a request. */
val planSchemaText: String by lazy { planSchema.toString() }

private fun schemaOf(descriptor: SerialDescriptor): JsonObject = buildJsonObject {
    when (descriptor.kind) {
        StructureKind.CLASS -> {
            put("type", "object")
            put("properties", buildJsonObject {
                for (i in 0 until descriptor.elementsCount) {
                    put(descriptor.getElementName(i), elementSchema(descriptor, i))
                }
            })
            val required = (0 until descriptor.elementsCount)
                .filter { !descriptor.isElementOptional(it) }
                .map { JsonPrimitive(descriptor.getElementName(it)) }
            put("required", JsonArray(required))
        }
        StructureKind.LIST -> {
            put("type", "array")
            put("items", schemaOf(descriptor.getElementDescriptor(0)))
        }
        SerialKind.ENUM -> {
            put("type", "string")
            val words = (0 until descriptor.elementsCount).map { JsonPrimitive(descriptor.getElementName(it)) }
            put("enum", JsonArray(words))
        }
        PrimitiveKind.STRING -> put("type", "string")
        PrimitiveKind.INT -> put("type", "integer")
        PrimitiveKind.BOOLEAN -> put("type", "boolean")
        else -> error("the plan has a field of a kind the schema does not know: ${descriptor.kind}")
    }
}

/**
 * One property of a class: its schema, `nullable` when the type is, and with the limit on a list that the plan states.
 */
private fun elementSchema(parent: SerialDescriptor, index: Int): JsonElement {
    val element = parent.getElementDescriptor(index)
    val base = schemaOf(element)
    val isDevices = parent.serialName.removeSuffix("?").substringAfterLast('.') == "BannerDevices"
    val most = if (isDevices) MAX_BANNER_PANELS else MAX_PANELS
    val limited = if (parent.getElementName(index) == "panels") {
        JsonObject(base + ("maxItems" to JsonPrimitive(most)) + ("minItems" to JsonPrimitive(0)))
    } else {
        base
    }

    return if (element.isNullable) JsonObject(limited + ("nullable" to JsonPrimitive(true))) else limited
}
