package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.MAX_BANNER_PANELS
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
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
 * a provider that wants them in capitals changes them on the way out. The plan's art direction (direction) and
 * the keys of its story (storyRows, storyAtFoot, storyAtTop, storyCrop with its anchors, and storyLogoScale) and the exact anchors of its classes (pictureAnchors) are the keys the reader takes and
 * the schema does not state: a model that writes a plan by hand writes none of them, and the studio sets the direction when it expands one
 * (DirectionSchema.kt is the schema of that answer) and the story's keys when it fits the words to the story. Nor does it state the
 * seam and the riders of a shape or the wide and the strip layouts of a plan, which a stored plan may carry and the
 * prompt does not yet describe: they are properties the reader takes and a request does not offer.
 */
val planSchema: JsonObject by lazy { withoutSeams(withoutStudioKeys(schemaOf(LayoutPlan.serializer().descriptor, ::planListLimit))) }

/** [planSchema] as the text of a request. */
val planSchemaText: String by lazy { planSchema.toString() }

/** The seven properties of a plan that the studio sets and a model is never asked for (PlanForm.kt withholds them from an answer). */
private val studioKeys = setOf("direction", "storyRows", "storyAtFoot", "storyAtTop", "storyCrop", "storyLogoScale", "pictureAnchors")

/** [schema] of a plan without its direction, storyRows, storyAtFoot, storyAtTop, storyCrop, storyLogoScale and pictureAnchors properties, the seven the studio sets. */
private fun withoutStudioKeys(schema: JsonObject): JsonObject {
    val properties = schema.getValue("properties") as JsonObject

    return JsonObject(schema + ("properties" to JsonObject(properties - studioKeys)))
}

/** [schema] of a plan without the seam and the riders of each of its five shapes and without its wide and strip layouts. */
private fun withoutSeams(schema: JsonObject): JsonObject = schema.withProperty("layouts") { layouts ->
    planShapes.fold(layouts.withoutProperties("wide", "strip")) { acc, shape ->
        acc.withProperty(shape.word) { it.withoutProperties("seam", "riders") }
    }
}

/** This class schema with the properties called [names] taken out; the keys that are required are not touched. */
private fun JsonObject.withoutProperties(vararg names: String): JsonObject {
    val properties = getValue("properties") as JsonObject

    return JsonObject(this + ("properties" to JsonObject(properties - names.toSet())))
}

/** This class schema with its property [name] changed by [change]. */
private fun JsonObject.withProperty(name: String, change: (JsonObject) -> JsonObject): JsonObject {
    val properties = getValue("properties") as JsonObject

    return JsonObject(this + ("properties" to JsonObject(properties + (name to change(properties.getValue(name) as JsonObject)))))
}

/**
 * The most items the list property [name] of [parent] may hold in the plan: the panels of a shape or of a banner. Null
 * for every other property.
 */
private fun planListLimit(parent: SerialDescriptor, name: String): Int? = when {
    name != "panels" -> null
    parent.serialName.removeSuffix("?").substringAfterLast('.') == "BannerDevices" -> MAX_BANNER_PANELS
    else -> MAX_PANELS
}

/**
 * The schema of [descriptor], written as the plan's own is: the walk that [planSchema] and the direction's schema share.
 * [listLimit] gives the most items a list property of a class may hold, from the class's descriptor and the property's
 * name, or null for no limit; a limited list carries maxItems and minItems 0.
 */
internal fun schemaOf(descriptor: SerialDescriptor, listLimit: (SerialDescriptor, String) -> Int?): JsonObject = buildJsonObject {
    when (descriptor.kind) {
        StructureKind.CLASS -> {
            put("type", "object")
            put("properties", buildJsonObject {
                for (i in 0 until descriptor.elementsCount)
                    put(descriptor.getElementName(i), elementSchema(descriptor, i, listLimit))
            })
            val required = (0 until descriptor.elementsCount)
                .filter { !descriptor.isElementOptional(it) }
                .map { JsonPrimitive(descriptor.getElementName(it)) }
            put("required", JsonArray(required))
        }
        StructureKind.LIST -> {
            put("type", "array")
            put("items", schemaOf(descriptor.getElementDescriptor(0), listLimit))
        }
        SerialKind.ENUM -> {
            put("type", "string")
            val words = (0 until descriptor.elementsCount).map { JsonPrimitive(descriptor.getElementName(it)) }
            put("enum", JsonArray(words))
        }
        PrimitiveKind.STRING -> put("type", "string")
        PrimitiveKind.INT -> put("type", "integer")
        PrimitiveKind.DOUBLE -> put("type", "number")
        PrimitiveKind.BOOLEAN -> put("type", "boolean")
        else -> error("the plan has a field of a kind the schema does not know: ${descriptor.kind}")
    }
}

/**
 * One property of a class: its schema, `nullable` when the type is, and with the limit on a list that the plan states.
 */
private fun elementSchema(
    parent: SerialDescriptor,
    index: Int,
    listLimit: (SerialDescriptor, String) -> Int?
): JsonElement {
    val element = parent.getElementDescriptor(index)
    val base = schemaOf(element, listLimit)
    val most = listLimit(parent, parent.getElementName(index))
    val limited = if (most != null) JsonObject(base + ("maxItems" to JsonPrimitive(most)) + ("minItems" to JsonPrimitive(0))) else base

    return if (element.isNullable) JsonObject(limited + ("nullable" to JsonPrimitive(true))) else limited
}
