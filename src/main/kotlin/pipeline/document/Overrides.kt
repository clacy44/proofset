package io.github.clacy44.creative.pipeline.document

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

/** Properties that are never recorded as overrides: identity, linkage and bookkeeping (B.4). */
private val neverOverrides = setOf("type", "id", "name", "slot", "link", "overrides", "groupId", "locked")

/** Properties a rebuild always keeps from the current document, whatever the template says. */
private val keptFromCurrent = listOf("overrides", "groupId", "locked")

/** The overrides that are the user's words and pictures; the rest (position, size, style) belongs to a layout. */
val contentOverrides = setOf("text", "lines", "asset")

private fun encodeLayer(layer: Layer): JsonObject = documentJson.encodeToJsonElement(Layer.serializer(), layer) as JsonObject

private fun decodeLayer(obj: JsonObject): Layer = documentJson.decodeFromJsonElement(Layer.serializer(), obj)

/**
 * What a save changes about overrides (B.4), for the server to run on every save: for each slot layer present in both
 * documents, every top-level property whose encoded value changed is added to the layer's overrides; a slot layer of
 * [old] missing from [new] adds its slot to removedSlots. Overrides already recorded are kept, so a client cannot clear
 * them with a save (resetting goes through its own route). Layers without a slot, and every other field, pass through.
 */
fun trackOverrides(old: CreativeDocument, new: CreativeDocument): CreativeDocument {
    val before = old.layers.filter { it.slot != null }.associateBy { it.slot }
    val kept = new.layers.mapNotNull { it.slot }.toSet()
    val layers = buildList {
        new.layers.mapTo(this) { layer ->
            val previous = layer.slot?.let { before[it] } ?: return@mapTo layer
            val changed = changedProperties(previous, layer)
            val overrides = buildSet {
                addAll(previous.overrides)
                addAll(layer.overrides)
                addAll(changed)
            }

            if (overrides == layer.overrides)
                layer
            else
                withOverrides(layer, overrides)
        }
    }

    val removed = before.keys.filterNotNull().filter { it !in kept }
    val removedSlots = buildSet {
        addAll(old.removedSlots)
        addAll(new.removedSlots)
        addAll(removed)
    }

    return new.copy(layers = layers, removedSlots = removedSlots)
}

private fun changedProperties(old: Layer, new: Layer): Set<String> {
    val a = encodeLayer(old)
    val b = encodeLayer(new)

    return (a.keys + b.keys).filter { it !in neverOverrides && a[it] != b[it] }.toSet()
}

private fun withOverrides(layer: Layer, overrides: Set<String>): Layer {
    val obj = encodeLayer(layer)
    val sorted = buildJsonArray { overrides.sorted().forEach { add(JsonPrimitive(it)) } }

    return decodeLayer(JsonObject(obj + ("overrides" to sorted)))
}

/**
 * Rebuilds a document from the template's new output without losing hand edits (B.4). [fresh] is what the template
 * makes now for the same format, product and locale; [current] is what is saved. The result has every slot layer of
 * [fresh] that the user did not delete, each property named in the matching current layer's overrides copied from
 * current; the user-added layers unchanged; current's order, with a new slot layer placed directly above the nearest
 * layer that precedes it in [fresh]; no slot layer the template no longer has. artboard and origin come from [fresh],
 * removedSlots and revision from [current].
 *
 * A document holds its picture as one hero or as a backdrop with the product above it ([standInSlots]): a layer of one
 * kind that the template no longer has is replaced, at the place where it stood, by the fresh layers of the other kind
 * (they take its group), and the person's removal of the whole picture is not undone by the other kind.
 *
 * That is for the same design. When [fresh] was made by another design than [current] was (their origin templateId
 * differs: a switch, however it came about) a position, a size or a stacking set for one design means nothing in
 * another, so the slot layers stand in [fresh]'s order and only the content overrides (text, lines, asset) carry over,
 * or every override when [keepAll] is set (see [switchRebuild]). [keepAll] has no meaning for the same design, which
 * keeps all of them.
 */
fun mergeRebuild(fresh: CreativeDocument, current: CreativeDocument, keepAll: Boolean = false): CreativeDocument {
    val from = current.origin?.templateId
    val to = fresh.origin?.templateId

    if (from != null && to != null && from != to)
        return switchRebuild(fresh, current, keepAll)

    val freshBySlot = fresh.layers.filter { it.slot != null }.associateBy { it.slot }
    val currentBySlot = current.layers.filter { it.slot != null }.associateBy { it.slot }
    val result = mutableListOf<Layer>()

    for (layer in current.layers) {
        when (val slot = layer.slot) {
            null -> result += layer
            in freshBySlot -> {
                val freshLayer = freshBySlot.getValue(slot).takeIf { slot !in current.removedSlots }
                freshLayer?.let { result += carryOver(it, layer) }
            }
            else -> standInSlots(slot).mapNotNull { freshBySlot[it] }
                .filter { it.slot !in currentBySlot && !isRemoved(it.slot, current.removedSlots) }
                .forEach { standIn ->
                    val groupId = layer.groupId
                    result += if (groupId == null) {
                        standIn
                    } else {
                        withProperties(standIn, "groupId" to JsonPrimitive(groupId))
                    }
                }
        }
    }

    val present = result.mapNotNull { it.slot }.toMutableSet()
    fresh.layers.forEachIndexed { index, layer ->
        val slot = layer.slot ?: return@forEachIndexed

        if (slot in present || isRemoved(slot, current.removedSlots) || slot in currentBySlot)
            return@forEachIndexed

        val anchor = fresh.layers.take(index).lastOrNull { it.slot != null && it.slot in present }
        val at = if (anchor == null) 0 else endOfGroup(result, result.indexOfFirst { it.slot == anchor.slot }) + 1
        result.add(at, layer)
        present += slot
    }

    return fresh.copy(layers = result, removedSlots = current.removedSlots, revision = current.revision)
}

private const val HERO_SLOT = "hero"
private val splitPictureSlots = listOf("backdrop", "product")

/**
 * The slots of the other kind of picture that take the place of [slot] when a rebuild changes a creative between one
 * photograph (slot "hero") and the product alone over its backdrop (slots "backdrop" and "product"): the hero is
 * replaced by both, the backdrop by the hero, and the product by nothing, because the backdrop stood below it and has
 * already been replaced.
 */
private fun standInSlots(slot: String): List<String> = when (slot) {
    HERO_SLOT -> splitPictureSlots
    splitPictureSlots.first() -> listOf(HERO_SLOT)
    else -> emptyList()
}

/**
 * Whether a fresh layer of [slot] is one the person deleted: its own slot, or the picture it stands in for when the
 * person deleted the whole of it.
 */
private fun isRemoved(slot: String?, removed: Set<String>): Boolean = slot in removed || when (slot) {
    HERO_SLOT -> removed.containsAll(splitPictureSlots)
    in splitPictureSlots -> HERO_SLOT in removed
    else -> false
}

/** The index of the last layer of the group that the layer at [index] belongs to, or [index] when it is in none. */
private fun endOfGroup(layers: List<Layer>, index: Int): Int {
    val group = layers[index].groupId ?: (layers[index] as? Layer.Group)?.id ?: return index

    var end = index
    while (end + 1 < layers.size && layers[end + 1].groupId == group) end++

    return end
}

/**
 * The fresh layer with the properties the current one overrides, and its overrides, group and lock; with [only] given,
 * just the overrides named in it (and only those stay recorded as overrides).
 */
private fun carryOver(fresh: Layer, current: Layer, only: Set<String>? = null): Layer {
    val from = encodeLayer(current)
    val into = encodeLayer(fresh)

    if (from["type"] != into["type"])
        return fresh // the template changed what this slot is: nothing to carry over

    val merged = into.toMutableMap()
    val names = if (only == null) current.overrides else current.overrides.filter { it in only }.toSet()

    for (name in names) {
        if (name in neverOverrides)
            continue

        val value: JsonElement? = from[name]

        if (value != null)
            merged[name] = value
        else
            merged.remove(name)
    }

    for (name in keptFromCurrent) {
        val value = from[name]

        if (value != null)
            merged[name] = value
        else
            merged.remove(name)
    }

    val carried = decodeLayer(JsonObject(merged))

    return if (only == null || carried.overrides == names)
        carried
    else
        withOverrides(carried, names)
}

/**
 * A group that stays whole after a switch: the group layer, its slot layers (in the new order, next to each other) and
 * its layers of the person.
 */
private class KeptGroup(
    val group: Layer,
    val slots: List<String>,
    val own: Map<String?, List<Layer>>
)

/**
 * Layers of the person that go together: where they are in the current document, the slot below them there, and the
 * layers.
 */
private class OwnBlock(
    val at: Int,
    val anchor: String?,
    val layers: List<Layer>
)

/**
 * The layers of the person in [group], from where the group layer stands in [layers] over its members, by the slot
 * layer of [slots] that lay below them (null: none, so directly after the group layer).
 */
private fun ownInGroup(layers: List<Layer>, group: Layer, slots: Set<String>): Map<String?, List<Layer>> {
    val own = mutableMapOf<String?, MutableList<Layer>>()
    var anchor: String? = null
    var index = layers.indexOfFirst { it.id == group.id } + 1

    while (index in layers.indices && layers[index].groupId == group.id) {
        val layer = layers[index++]
        val slot = layer.slot

        if (slot != null) {
            if (slot in slots)
                anchor = slot
        } else if (layer !is Layer.Group)
            own.getOrPut(anchor) { mutableListOf() } += layer
    }

    return own
}

/** The layer with the named properties of its encoding replaced, or removed for a null value. */
private fun withProperties(layer: Layer, vararg changes: Pair<String, JsonElement?>): Layer {
    val obj = encodeLayer(layer).toMutableMap()

    for ((name, value) in changes)
        if (value != null)
            obj[name] = value
        else
            obj.remove(name)

    return decodeLayer(JsonObject(obj))
}

private const val BACKGROUND_SLOT = "background"

/**
 * The slot of the fresh document that a layer of the person stays above when the slot layer it lay above is [slot]:
 * that slot, or the layer that stands in for it ([standInSlots]), or null when there is none.
 */
private fun standInAnchor(slot: String, slots: Set<String>): String? = when (slot) {
    in slots -> slot
    HERO_SLOT -> splitPictureSlots.lastOrNull { it in slots }
    in splitPictureSlots -> HERO_SLOT.takeIf { it in slots }
    else -> null
}

/**
 * [mergeRebuild] for a document that another design made than [current] was (a switch):
 * - the slot layers stand in [fresh]'s order, whatever the order of [current] was, and are [fresh]'s layers with the
 *   content overrides (text, lines, asset) of the matching current layer of the same type, or all of its overrides when
 *   [keepAll];
 * - a slot the person removed stays removed, except one whose fresh layer is a shape: decoration belongs to the design,
 *   so the new design's shape of that name comes back, and it leaves removedSlots;
 * - the person's own layers (no slot) are never lost and keep their order among themselves: each goes directly above
 *   the nearest slot layer that lay below it in [current] and is still in the result, or just above the background when
 *   there is none;
 * - a group stays whole when its slot layers are next to each other in the new order (its own layers stay directly
 *   above the slot layer of the group that lay below them in [current], or directly after the group layer when there is
 *   none), else its slot layers leave it; a group left with no member goes; a layer of the person whose id a slot layer
 *   of the new design takes is renamed. The result validates.
 */
private fun switchRebuild(fresh: CreativeDocument, current: CreativeDocument, keepAll: Boolean): CreativeDocument {
    val slotIds = fresh.layers
        .filter { it.slot != null }
        .map { it.id }
        .toSet()

    val layers = renameOwn(current.layers, slotIds)
    val currentBySlot = layers.filter { it.slot != null }.associateBy { it.slot }
    val restored = mutableSetOf<String>()
    val carried = fresh.layers.mapNotNull { layer ->
        val slot = layer.slot ?: return@mapNotNull null

        when {
            slot in current.removedSlots && layer is Layer.Shape -> layer.also { restored += slot }
            isRemoved(slot, current.removedSlots) -> null
            else -> {
                val only = when {
                    keepAll -> null
                    layer is Layer.Shape -> contentOverrides
                    else -> contentOverrides + "visible"
                }
                currentBySlot[slot]?.let { carryOver(layer, it, only) } ?: layer
            }
        }
    }
    val slots = carried.mapNotNull { it.slot }.toSet()

    // Which groups stay: whole in the run of their slot layers, or as layers of the person alone.
    val groups = layers.filter { it is Layer.Group && it.slot == null }.associateBy { it.id }
    val kept = mutableMapOf<String, KeptGroup>()
    val aloneGroups = mutableSetOf<String>()

    for (group in groups.values) {
        val at = carried.indices.filter { carried[it].groupId == group.id }
        val groupSlots = at.map { carried[it].slot!! }
        val own = ownInGroup(layers, group, groupSlots.toSet())

        if (at.isNotEmpty() && at.last() - at.first() == at.size - 1)
            kept[group.id] = KeptGroup(group, groupSlots, own)
        else if (own.isNotEmpty())
            aloneGroups += group.id
    }

    val slotLayers = carried.map { layer ->
        val leavesGroup = layer.groupId?.let { it !in kept } == true

        if (leavesGroup)
            withProperties(layer, "groupId" to null)
        else
            layer
    }

    // The layers of the person, each with the slot layer it goes above.
    val blocks = mutableListOf<OwnBlock>()
    var anchor: String? = null
    layers.forEachIndexed { index, layer ->
        val slot = layer.slot
        when {
            slot != null -> standInAnchor(slot, slots)?.let { anchor = it }
            layer is Layer.Group -> if (layer.id in aloneGroups) {
                val members = layers.filter { it.slot == null && it !is Layer.Group && it.groupId == layer.id }
                blocks += OwnBlock(index, anchor, listOf(layer) + members)
            }
            layer.groupId?.let { it in groups } == true -> {} // goes with its group
            else -> {
                val own = if (layer.groupId == null)
                    layer
                else
                    withProperties(layer, "groupId" to null)

                blocks += OwnBlock(index, anchor, listOf(own))
            }
        }
    }
    val home = if (BACKGROUND_SLOT in slots) BACKGROUND_SLOT else null
    val above = blocks
        .groupBy { it.anchor ?: home }
        .mapValues { (_, list) -> list.sortedBy { it.at }.flatMap { it.layers } }

    val result = mutableListOf<Layer>()
    result += above[null].orEmpty()

    for (layer in slotLayers) {
        val group = layer.groupId?.let(kept::get)

        if (group != null && group.slots.first() == layer.slot) {
            result += group.group
            result += group.own[null].orEmpty()
        }

        result += layer

        if (group == null)
            result += above[layer.slot].orEmpty()
        else {
            result += group.own[layer.slot].orEmpty()

            if (group.slots.last() == layer.slot)
                group.slots.forEach { result += above[it].orEmpty() }
        }
    }

    val layersOut = withoutBrokenGroups(result)
    val removedSlots = current.removedSlots - restored

    return fresh.copy(layers = layersOut, removedSlots = removedSlots, revision = current.revision)
}

/**
 * [layers] where each layer of the person whose id is one of [taken] (the slot layers of the new design) has another
 * id, and the groupId that named it follows.
 */
private fun renameOwn(layers: List<Layer>, taken: Set<String>): List<Layer> {
    val used = (layers.map { it.id } + taken).toMutableSet()
    val renamed = layers.filter { it.slot == null && it.id in taken }.associate { layer ->
        val freeId = generateSequence(2) { it + 1 }
            .map { "${layer.id.take(58)}-$it" }
            .first { it !in used }
        used += freeId

        layer.id to freeId
    }

    if (renamed.isEmpty())
        return layers

    return layers.map { layer ->
        val id = if (layer.slot == null)
            renamed[layer.id]
        else
            null

        val group = layer.groupId?.let(renamed::get)
        val changes = listOfNotNull(
            id?.let { "id" to JsonPrimitive(it) },
            group?.let { "groupId" to JsonPrimitive(it) }
        )

        if (id == null && group == null)
            layer

        else withProperties(layer, *changes.toTypedArray())
    }
}

/**
 * [layers] where a layer that names a group it is not directly after (or that is no group) leaves the group, and a
 * group with no member goes. A last guard: the placement above already keeps every group whole.
 */
private fun withoutBrokenGroups(layers: List<Layer>): List<Layer> {
    val groups = layers
        .filterIsInstance<Layer.Group>()
        .map { it.id }
        .toSet()
    val out = mutableListOf<Layer>()
    for (layer in layers) {
        val id = layer.groupId
        val follows = out.lastOrNull()?.let { it.id == id || it.groupId == id } == true
        val fits = id == null || (layer !is Layer.Group && id in groups && follows)

        out += if (fits)
            layer
        else
            withProperties(layer, "groupId" to null)
    }

    val used = out.mapNotNull { it.groupId }.toSet()

    return out.filter { it !is Layer.Group || it.id in used }
}
