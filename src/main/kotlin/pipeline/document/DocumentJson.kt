package io.github.clacy44.creative.pipeline.document

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The one JSON instance for creative documents: the studio's files, its API and the pipeline's saved documents all use
 * it.
 */
val documentJson = Json {
    classDiscriminator = "type" // Layer and Fill subtypes
    encodeDefaults = true // the browser always receives every field
    explicitNulls = false // a null field is omitted; an absent field decodes to its default
    ignoreUnknownKeys = false // a typo is an error, as for the brief
}

fun encodeDocument(document: CreativeDocument): String =
    documentJson.encodeToString(CreativeDocument.serializer(), document)

/**
 * Decodes a document. A schema newer than this code is refused rather than half-read; a future incompatible schema adds
 * its migration here, before the final decode. Throws [SerializationException] (or [IllegalArgumentException]) for bad
 * input.
 */
fun decodeDocument(text: String): CreativeDocument {
    val tree = documentJson.parseToJsonElement(text)
    val schema = (tree as? JsonObject)?.get("schema")?.jsonPrimitive?.int ?: DOCUMENT_SCHEMA
    if (schema !in 1..DOCUMENT_SCHEMA) {
        throw SerializationException(
            "document schema $schema is not supported (this version reads 1 to $DOCUMENT_SCHEMA)"
        )
    }

    return documentJson.decodeFromJsonElement(CreativeDocument.serializer(), tree.jsonObject)
}

/** The form of a layer id: 1 to 64 letters, digits, hyphens or underscores. */
internal val layerIdPattern = Regex("[A-Za-z0-9_-]{1,64}")

/**
 * Every problem with [document] as an actionable sentence, in document order; an empty list means it is valid. Run on
 * every load and save.
 */
fun validateDocument(document: CreativeDocument): List<String> = buildList {
    val a = document.artboard
    if (a.width !in 16..4096) add("artboard width must be 16 to 4096 px, but is ${a.width}")
    if (a.height !in 16..4096) add("artboard height must be 16 to 4096 px, but is ${a.height}")
    a.background?.let { checkColor("artboard background", it) }

    val s = a.safeArea
    if (listOf(s.top, s.right, s.bottom, s.left).any { !it.isFinite() || it < 0 }) {
        add("artboard safeArea insets must be zero or more, but are ${s.top}, ${s.right}, ${s.bottom}, ${s.left}")
    }
    if (document.schema !in 1..DOCUMENT_SCHEMA) add("schema must be 1 to $DOCUMENT_SCHEMA, but is ${document.schema}")

    val seen = mutableSetOf<String>()
    document.layers.forEach { layer ->
        if (!layerIdPattern.matches(layer.id)) add("layer id \"${layer.id}\" must be 1 to 64 letters, digits, - or _")
        else if (!seen.add(layer.id)) add("layer id \"${layer.id}\" is used by more than one layer")
        checkLayer(layer)
    }
    checkGroups(document.layers)
}

/** Groups do not nest, a groupId names a group, and a group's members follow it directly with nothing between them. */
private fun MutableList<String>.checkGroups(layers: List<Layer>) {
    val groups = layers.filterIsInstance<Layer.Group>().associateBy { it.id }
    layers.forEachIndexed { index, layer ->
        val gid = layer.groupId ?: return@forEachIndexed

        if (layer is Layer.Group) {
            add("group \"${layer.id}\" must not be inside another group (groups do not nest)")
        } else if (gid !in groups) {
            add("layer \"${layer.id}\" has groupId \"$gid\", which is not a group in this document")
        } else if (index == 0 || (layers[index - 1].groupId != gid && layers[index - 1].id != gid)) {
            add(
                "layer \"${layer.id}\" is not next to the other members of group \"$gid\" " +
                    "(members must be contiguous, directly after the group)"
            )
        }
    }
}
