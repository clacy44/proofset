package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.document.model.ResetOverride

/**
 * Takes the named properties of the named layers out of their overrides (the "reset" of a save, B.4); the caller then
 * merges with the template's output so that they take the template's value again. A layer id the creative does not have
 * is a 400.
 */
fun clearOverrides(document: CreativeDocument, reset: List<ResetOverride>): CreativeDocument {
    if (reset.isEmpty()) return document

    val ids = document.layers.map { it.id }.toSet()
    reset.firstOrNull { it.layerId !in ids }?.let {
        throw badRequest("The reset names layer \"${it.layerId}\", which this creative does not have.")
    }
    val names = reset.groupBy({ it.layerId }, { it.properties }).mapValues { (_, lists) -> lists.flatten().toSet() }

    return document.copy(
        layers = document.layers.map { layer ->
            val drop = names[layer.id]
            if (drop == null || layer.overrides.none { it in drop }) {
                layer
            } else {
                layer.withOverrides(layer.overrides - drop)
            }
        }
    )
}

/**
 * A template slot belongs to one layer; a copy of a slot layer must have its slot cleared by the client (it is then a
 * layer the user added).
 */
fun slotProblems(document: CreativeDocument): List<String> {
    val duplicated = document.layers
        .mapNotNull { it.slot }
        .groupingBy { it }
        .eachCount()
        .filterValues { it > 1 }
        .keys

    return duplicated.map {
        "template slot \"$it\" is used by more than one layer; a copy of a template layer must have no slot"
    }
}
