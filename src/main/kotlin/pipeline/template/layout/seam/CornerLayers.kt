package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.groundColors
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.productBox
import io.github.clacy44.creative.pipeline.template.plan.direct.law.cornerProductIn
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import java.util.Locale
import kotlin.math.max

/** The parts of the corner mark [rider] draws at [frame]: the strokes of a swath, the fan of dots. */
internal fun cornerParts(rider: RiderSpec, frame: Frame): List<CornerPart> {
    val corner = cornerAt(rider.at)

    return if (rider.kind == RiderShape.SWATH) swathStrokes(corner, rider.length, frame) else dotsFan(corner, rider.length, frame)
}

/**
 * The layers of the corner mark [rider] at [frame], in the rider's color and opacity: "rider-N-<kind>-k" for the k-th part,
 * as the parts of the seam's riders are named, so that the builder takes a part out where it meets the product, as it does
 * theirs (dropMarksOnProduct).
 */
internal fun cornerLayers(rider: RiderSpec, frame: Frame, parts: List<CornerPart> = cornerParts(rider, frame)): List<Layer.Shape> {
    val kind = rider.kind.name.lowercase()

    return parts.mapIndexed { i, part ->
        val slot = "${rider.slot}-$kind-${i + 1}"

        Layer.Shape(
            id = slot,
            name = "Rider ${rider.slot.removePrefix("rider-")} $kind ${i + 1}",
            slot = slot,
            x = part.box.x,
            y = part.box.y,
            width = part.box.width,
            height = part.box.height,
            opacity = rider.opacity,
            shape = part.shape,
            points = part.points,
            fill = Fill.Solid(rider.color)
        )
    }
}

/** Says in [trace], for each of [parts], what of [words] (labeled boxes) lies nearest to it and how far, in pixels and in shares of the short side. */
private fun LayoutBuilder.traceGaps(trace: MutableList<String>, parts: List<CornerPart>, words: List<Pair<String, Box>>) {
    parts.forEach { part ->
        val (label, gap) = words.map { (label, box) -> label to part.gapTo(box, frame.u) }.minByOrNull { it.second } ?: return@forEach
        val reach = max(part.box.width, part.box.height) / frame.u

        trace.add("a ${part.corner} part reaching ${"%.3f".format(Locale.ROOT, reach)} lies ${"%.1f".format(Locale.ROOT, gap)} px, ${"%.4f".format(Locale.ROOT, gap / frame.u)} of the short side, from the nearest $label")
    }
}

/** How the reason of a stroke that stands in another corner than it asked for begins: the stroke is drawn, so the entry says it is not left out. */
internal const val STROKE_MOVED = "its stroke was moved from the "

/**
 * The boxes a slid stroke keeps off or crosses wholly: the visible photograph's window cut to the artboard and the seam's own layers (its wedge, bands,
 * ghosts and outlines), as built before the corner marks are placed.
 */
private fun LayoutBuilder.seamBoxes(): List<Box> {
    val artboard = Box(0.0, 0.0, frame.width, frame.height)

    return layers.mapNotNull { layer ->
        when {
            layer is Layer.Image && layer.visible && (layer.slot == "hero" || layer.slot == "backdrop") -> intersect(artboard, layerBox(layer))
            layer is Layer.Shape && layer.visible && layer.slot.orEmpty().let { it.startsWith("seam") || Regex("rider-\\d+-(band|ghost|outline|echo)").containsMatchIn(it) } -> layerBox(layer)
            else -> null
        }
    }
}

/** [box] grown by [room] on every side. */
private fun grown(box: Box, room: Double): Box = Box(box.x - room, box.y - room, box.width + 2 * room, box.height + 2 * room)

/**
 * Draws the corner marks of the seam of [layout] (the riders of the corner side), which are anchored at the artboard's
 * corners and need no window edge to lie on, at index [at], right after the picture, so that they are drawn over the ground and
 * the photograph and under the words, the button, the legal line, the logo and the badge. A part whose outline meets the box of
 * a text, the button, the logo or the badge ([keepOff]), each grown by the clearance, is taken out: the laws keep the marks clear
 * of them already ([keepOff], the boxes of the copy layers; the classes the builder fits keep clear of the words as set instead, [words]: the laid
 * lines of each text, see WordsKeepClear.kt), and what is left out here is decoration, not recorded in the origin's list of what was left out. In the classes the
 * builder fits ([cornerFitted]) each part is sized at this size ([fittedParts]), from the class's full reach down to the least the laws
 * tested (never under [DEVICE_SHAPE_MIN_PX]), and kept clear of the product's box, or of the laws' estimate of it where the photograph has no located subject
 * ([cornerProductIn]); the wide banner and the strip keep the marks the law sized, and a mark whose size at this size is under the class's floor is tried at the floor instead
 * ([unfittedLayers]). A fan of dots whose dots would lie on a photograph of unknown colors, reach too little contrast against the ground, or found no room at its
 * corner is tried at the other corners ([dotsOnKnownGround]). Every part left out and every fan moved is told in the builder's device notes. A part
 * that meets the product once it is placed is taken out later, with the parts of the seam's riders (dropMarksOnProduct); in a cut-out the marks lie above the product and
 * may not meet it.
 */
internal fun LayoutBuilder.placeCornerMarks(layout: ClassLayout, at: Int, keepOff: List<Box>, words: List<Pair<String, Box>> = keepOff.map { "copy" to it }) {
    val riders = layout.seam?.riders.orEmpty().filter { it.side == RiderPlace.CORNER }

    if (riders.isEmpty())
        return

    val avoided = keepOff.map { grown(it, CLEARANCE * frame.u) }
    val asSet = words.map { grown(it.second, CLEARANCE * frame.u) }
    val shape = layoutClassOf(template, format)
    val product = productBox() ?: estimatedProduct()
    var laid = 0
    // A rider's layers go in as soon as they are known, so that the next rider reads the ground as the build stands, strokes of the riders before it included.
    val lay = { made: List<Layer.Shape> ->
        layers.addAll(at + laid, made)
        laid += made.size
    }

    if (cornerFitted(shape)) {
        options.cornerTrace?.add("the marks are fitted to the product at ${product?.let { "${it.x.toInt()},${it.y.toInt()} ${it.width.toInt()}x${it.height.toInt()}" }}")

        val placed = mutableListOf<CornerPart>()
        val entered = mutableListOf<String>()
        riders.forEach { rider ->
            val moves = mutableListOf<String>()
            val asked = cornersOfOtherSwaths(riders, rider)
            val fitted = fittedParts(
                rider,
                frame,
                shape,
                asSet,
                product,
                words.map { word -> word.first },
                moves,
                seamBoxes(),
                smaller = options.smallerStrokes,
                earlier = placed.toList(),
                slidAlong = entered,
                trace = options.cornerTrace,
                askedByOthers = asked
            )

            val parts = when (rider.kind) {
                RiderShape.DOTS -> dotsOnKnownGround(
                    rider,
                    fitted.map { it.box },
                    shape,
                    cornerReaches(shape, rider.length, frame),
                    at + laid,
                    groundColors(),
                    asSet,
                    product,
                    placed,
                    asked
                ) ?: fitted
                else -> fitted
            }

            placed += parts

            dropped += moves.map { DroppedSlot(rider.slot, "$STROKE_MOVED$it: the words, the logo, the badge or the product stand there; it is not left out", DropKind.NO_ROOM) }

            lay(cornerLayers(rider, frame, parts))
        }

        slideNote = slideSentence(shape, entered)
        options.cornerTrace?.let { trace -> traceGaps(trace, placed, words) }
    } else
        riders.forEach { lay(unfittedLayers(it, shape, at + laid, avoided, asSet, product, cornersOfOtherSwaths(riders, it))) }
}

/** The corners the strokes of the swaths among [riders] other than [rider] are drawn at: each swath asks for its own corner and the one across its diagonal. */
private fun cornersOfOtherSwaths(riders: List<RiderSpec>, rider: RiderSpec): Set<FrameCorner> =
    riders.filter { it !== rider && it.kind == RiderShape.SWATH }.flatMap { listOf(cornerAt(it.at), cornerAt(it.at).opposite) }.toSet()

/**
 * The layers of the corner mark [rider] in a class the builder does not fit ([cornerFitted]), at index [at]: as the laws sized it where its reach at this size is at
 * least the floor of the class (for a stroke of the wide banner, [strokeFloor]: the least at which a stroke reads as one) and [DEVICE_SHAPE_MIN_PX] (its strokes that keep off [avoided]; its fan of dots whole or not at all); under it the mark is tried at the floor at its corner, and each stroke that
 * keeps clear there ([keepsClear] of [avoided], [asSet] and [product]) is drawn, the others are left out whole and told, never a chip. A fan of dots is drawn whole at the floor or not
 * at all; for a fan [dotsOnKnownGround] finds another corner where the one asked for would not read on the ground or has no room.
 */
private fun LayoutBuilder.unfittedLayers(
    rider: RiderSpec,
    shape: AspectClass,
    at: Int,
    avoided: List<Box>,
    asSet: List<Box>,
    product: Box?,
    askedByOthers: Set<FrameCorner>
): List<Layer.Shape> {
    val dots = rider.kind == RiderShape.DOTS
    val wideStroke = !dots && shape == AspectClass.WIDE && options.wideStrokeFloor
    val floor = max((if (wideStroke) strokeFloor(shape) else cornerFloor(shape)) * frame.u, DEVICE_SHAPE_MIN_PX)
    val written = cornerExtent(rider.length, frame)
    val keep = avoided + asSet
    val atFloor = written < floor

    val drawn = if (atFloor) {
        // The length at which a mark reaches exactly the floor; the strokes of the wide banner are drawn with their longer side at the floor.
        val parts =
            if (wideStroke) swathStrokesReaching(cornerAt(rider.at), floor, frame) else cornerParts(rider.copy(length = floor / (CORNER_NOMINAL * frame.u)), frame)
        val clear = parts.filter { it.keepsClear(keep, product, frame) }

        if (!dots)
            parts.filter { it !in clear }.forEach { deviceNotes += strokeOutSentence(aspectClassOf(format).subject, it.corner, floor / frame.u) }

        if (!dots || clear.size == parts.size)
            cornerLayers(rider, frame, clear)
        else
            emptyList()
    } else if (dots) {
        cornerParts(rider, frame).let { fan -> if (fan.all { it.keepsClear(keep, product, frame) }) cornerLayers(rider, frame, fan) else emptyList() }
    } else {
        cornerLayers(rider, frame).filter { layer -> avoided.none { meets(layer, it) } }
    }

    if (!dots)
        return drawn

    val moved = dotsOnKnownGround(rider, drawn.map { layerBox(it) }, shape, listOf(max(written, floor)), at, groundColors(), keep, product, emptyList(), askedByOthers)

    return if (moved == null) drawn else cornerLayers(rider, frame, moved)
}

/**
 * The box the laws take the product to stand in, in the window of the photograph drawn here, where the content does not say where it is
 * (a photograph with no located subject): a larger mark is then never drawn over a product that is there. Null with no photograph drawn.
 */
private fun LayoutBuilder.estimatedProduct(): Box? {
    val hero = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible } ?: return null
    val artboard = Box(0.0, 0.0, frame.width, frame.height)
    val window = intersect(artboard, layerBox(hero)) ?: return null

    return cornerProductIn(window, frame)
}
