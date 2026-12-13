package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.direct.law.paintKinds
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * [mends] with every sentence that makes a claim about a device held against what every creative of its class draws ([readings]: for each
 * class, one reading of each size of the class for each creative the campaign draws; null where the campaign draws too many creatives to read).
 * A sentence that is true of every creative stays as it was written. Otherwise it is told again so that it claims only what is true of all of
 * them: the device is drawn only where every creative draws it, left out only where none does, and a corner is named only where every creative
 * has it there. Where the creatives differ, the sentence says so without saying which words or which product. Where the sizes of a class differ,
 * one sentence names the sizes. A sentence of a class that has no reading and every sentence that makes no claim stay as they are. With no
 * readings at all, a sentence that says a device is drawn takes the forms that name nothing.
 */
internal fun trueDeviceSentences(mends: List<Mend>, readings: Map<AspectClass, List<SizeReading>>?): List<Mend> {
    if (readings == null)
        return unreadSentences(mends)

    val told = mutableListOf<Mend>()
    val rewritten = mutableSetOf<Pair<AspectClass, RiderKind>>()

    for (mend in mends) {
        val shape = mend.shape
        val claim = mend.claim
        val device = claim?.device
        val creatives = shape?.let { readings[it] }.orEmpty()

        if (shape == null || claim == null || device == null || creatives.isEmpty() || holds(claim, device, creatives)) {
            told += mend

            continue
        }

        if (rewritten.add(shape to device))
            told += replacement(mend, shape, device, mends, creatives)
    }

    return told
}

/** The sentences for a campaign too large to read: what says a device is drawn takes the form that names nothing, and the rest stays. */
private fun unreadSentences(mends: List<Mend>): List<Mend> {
    val told = mutableListOf<Mend>()
    val said = mutableSetOf<Triple<AspectClass, RiderKind, Boolean>>()

    for (mend in mends) {
        val shape = mend.shape
        val claim = mend.claim
        val device = claim?.device

        if (shape == null || claim == null || device == null || !claim.drawn) {
            told += mend

            continue
        }

        val named = claim.corners.isNotEmpty()
        val sentence = if (named) everywhere(shape, device) else somewhere(shape, device)

        if (said.add(Triple(shape, device, named)))
            told += Mend(shape, mend.kind, sentence, DeviceClaim(device, drawn = true))
    }

    return told
}

/** Whether the sentence that makes [claim] is true of every reading in [readings]. */
private fun holds(claim: DeviceClaim, device: RiderKind, readings: List<SizeReading>): Boolean = readings.all { reading ->
    val corners = reading.corners[device]

    if (claim.drawn) corners != null && (claim.corners.isEmpty() || corners == claim.corners.toSet()) else corners == null
}

/** The name of [device] as a sentence of the report calls it: marks of paint by their own word, the others as riders. */
private fun nameOf(device: RiderKind): String = if (device in paintKinds) device.directionWord() else "${device.directionWord()} rider"

/** The corners [corners] in words: "top left and bottom right corners". */
private fun cornerWords(corners: List<FrameCorner>): String = corners.joinToString(" and ") { it.words } + if (corners.size == 1) " corner" else " corners"

/** [names] as a list in a sentence: "a", "a and b", "a, b and c". */
private fun listed(names: List<String>): String = if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " and " + names.last()

/** The sentence for a device that every creative draws, at corners that differ from one creative to the next. */
private fun everywhere(shape: AspectClass, device: RiderKind): String =
    "The ${shape.subject} draws the ${nameOf(device)}; where it stands follows the words and the product."

/** The sentence for a device that some creatives draw and some do not. */
private fun somewhere(shape: AspectClass, device: RiderKind): String =
    "The ${shape.subject} draws the ${nameOf(device)} where the words and the product leave it room."

/** The sentences that replace [mend], which is not true of every creative of [shape], and the other sentences of [mends] about [device]. */
private fun replacement(mend: Mend, shape: AspectClass, device: RiderKind, mends: List<Mend>, readings: List<SizeReading>): List<Mend> {
    val claims = mends.filter { it.shape == shape }.mapNotNull { it.claim }
    val drawings = readings.groupBy { it.size }.mapValues { drawingOf(device, it.value) }
    val groups = drawings.entries.groupBy({ it.value }, { it.key }).entries.sortedBy { it.value.size }
    val only = groups.singleOrNull()?.key

    if (only == Drawing.None) {
        if (claims.any { it.device == device && !it.drawn })
            return emptyList()

        val cleared = claims.firstNotNullOfOrNull { claim -> claim.reason?.takeIf { claim.device == null && !claim.drawn } }
        val said = leftOutNotes(shape, device, readings).ifEmpty { listOf("The ${shape.subject} leaves out the ${nameOf(device)}: ${cleared ?: "the layout draws none of it"}.") }

        return listOf(Mend(shape, mend.kind, said.joinToString(" "), DeviceClaim(device, drawn = false)))
    }

    val sentence = when (only) {
        null -> naming(shape, device, groups.map { it.key to it.value })
        is Drawing.At -> single(shape, device, only.corners, readings)
        Drawing.Everywhere -> everywhere(shape, device)
        else -> somewhere(shape, device)
    }

    val named = (only as? Drawing.At)?.corners.orEmpty()

    return listOf(Mend(shape, mend.kind, sentence, DeviceClaim(device, drawn = true, corners = named)))
}

/** What [device] does as a sentence says it at the sizes whose drawing is [drawing]. */
private fun action(device: RiderKind, drawing: Drawing): String = when (drawing) {
    Drawing.None -> "leaves out the ${nameOf(device)}"
    is Drawing.At -> if (drawing.corners.isEmpty()) "draws the ${nameOf(device)}" else "draws the ${nameOf(device)} at the ${cornerWords(drawing.corners)}"
    Drawing.Everywhere -> "draws the ${nameOf(device)}, where it stands following the words and the product"
    Drawing.Somewhere -> "draws the ${nameOf(device)} where the words and the product leave it room"
}

/** The sentences that every reading of [readings] has among those [pick] gives: what the builder said of every creative. */
private fun common(readings: List<SizeReading>, pick: (SizeReading) -> List<String>): List<String> =
    readings.map(pick).reduce { kept, next -> kept.filter { it in next } }.distinct()

/** The sentences of the builder that say it left out [device] of every creative of [shape]. */
private fun leftOutNotes(shape: AspectClass, device: RiderKind, readings: List<SizeReading>): List<String> = common(readings) { reading ->
    reading.notes.filter {
        it.startsWith("The ${shape.subject} leaves out the") &&
            (" leaves out the ${device.directionWord()}" in it || (device == RiderKind.SWATH && " leaves out the stroke of the swath" in it))
    }
}

/**
 * The sentence for a class whose creatives all draw [device] at [corners]: the builder's own sentence where it moved the dots in every
 * creative, else the corners, the reasons it gave for each stroke it moved in every creative, and the sentence it gave for a stroke that slid
 * along an edge in every creative.
 */
private fun single(shape: AspectClass, device: RiderKind, corners: List<FrameCorner>, readings: List<SizeReading>): String {
    val own = common(readings) { reading -> reading.notes.filter { it.startsWith("The ${shape.subject} draws the dots at the ") } }

    if (device == RiderKind.DOTS && own.size == 1)
        return own.single()

    val moved = if (device == RiderKind.SWATH) common(readings) { it.moves } else emptyList()
    val why = if (moved.isEmpty()) "" else ": " + moved.joinToString("; ") { it.replaceFirst(": ", " because ") }
    val slid = if (device == RiderKind.SWATH) common(readings) { reading -> reading.notes.filter { it.startsWith("The ${shape.subject} draws the swath along") } } else emptyList()

    return "The ${shape.subject} ${action(device, Drawing.At(corners))}$why." + slid.joinToString("") { " $it" }
}

/**
 * The sentence for a class whose sizes differ: the sizes that draw the same are named together, the largest group of them last as the other
 * sizes of the class.
 */
private fun naming(shape: AspectClass, device: RiderKind, groups: List<Pair<Drawing, List<String>>>): String =
    groups.mapIndexed { i, (drawing, sizes) ->
        val where = if (i == groups.lastIndex) "the other ${shape.word} sizes" else listed(sizes)

        when (i) {
            0 -> "At $where the ${shape.subject} ${action(device, drawing)}"
            else -> "at $where it ${action(device, drawing)}"
        }
    }.joinToString("; ") + "."
