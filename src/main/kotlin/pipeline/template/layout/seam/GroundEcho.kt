package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.FRAME_PRODUCT_PAD
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.contrastOver
import io.github.clacy44.creative.pipeline.template.layout.groundColors
import io.github.clacy44.creative.pipeline.template.layout.inBands
import io.github.clacy44.creative.pipeline.template.layout.padded
import io.github.clacy44.creative.pipeline.template.layout.partOnPhotograph
import io.github.clacy44.creative.pipeline.template.layout.underPart
import io.github.clacy44.creative.pipeline.template.layout.productBox
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.BasicStroke
import java.awt.geom.Area

/** The colors an echo drawn on the ground's side is tried in, in order: the first that reaches [DEVICE_FLOOR] against the ground there is drawn. */
private val groundEchoColors = listOf("brand:accent", "brand:secondary", "brand:ink")

/**
 * The least an echo's line of an arc seam bulges from its chord, as a share of its run, for it to read as a curve and not as a straight rule: a line that bulges less than a twentieth of its run
 * (a shallow arc cut to a part of its span, at a narrow size) is read as flat, and an echo repeats the seam's own shape.
 */
private const val ECHO_MIN_BULGE = 0.05

/** The slot of the logo's plate. */
private const val PLATE_SLOT = "logo-plate"

/** What the origin says when an echo is drawn on the ground's side. */
private fun groundEchoSentence(word: String): String = "The $word draws the seam's echo on the ground's side: on the photograph it cannot be shown to read."

/**
 * Draws each echo of the seam that was planned on the photograph's side on the ground's side of the seam instead, where a photograph whose colors the build does not know lies
 * under it ([GroundColors.under]): the same offsets, mirrored across the seam, in the first of the brand's accent, secondary and ink that reaches [DEVICE_FLOOR] against the ground
 * there, at the rider's own opacity and the line's width floor. It is drawn whole or not at all: every line of it keeps clear of the words, the button, the logo and its plate,
 * the badge (each grown by [CLEARANCE] of the short side, and in a story whole as the story's own step reads them) and the product (grown by [FRAME_PRODUCT_PAD]), and reaches the floor. An
 * echo that the ground's side cannot hold is left as it is, and noted in [SeamEchoes.unmoved], and [holdDeviceStrength] takes it out whole and says why; the story's own step leaves
 * such an echo to that check, so that a story tells its echo once. A line also keeps clear of every other rider of the seam (each grown by [CLEARANCE] of the
 * short side), so that it never lies over them or changes the ground they are judged against. Where the seam is an arc, every line also bulges by at least [ECHO_MIN_BULGE] of its run, else
 * the echo is left out whole like any other that the ground's side cannot hold. Runs when everything over the picture is final, before the story's step and before that check.
 * Told in the origin's device note.
 */
internal fun LayoutBuilder.drawEchoesOnGround() {
    val planned = seamEchoes ?: return
    val keepClear = keepClearBoxes()
    val product = productBox()?.padded(FRAME_PRODUCT_PAD)

    for (rider in planned.riders) {
        val others = otherSeamLayers(rider)
        val ground = groundColors()
        val own = layers.withIndex().filter { (_, layer) -> layer is Layer.Shape && layer.slot.orEmpty().startsWith("${rider.slot}-echo-") }
        val at = own.firstOrNull()?.index ?: endOfSeam() ?: continue
        val onPhotograph = riderEcho(rider, planned.line, frame).any { ground.partOnPhotograph(at, it) }

        if (!onPhotograph)
            continue

        val moved = groundEchoOf(rider, planned, ground, keepClear, others, product, at)

        if (moved == null) {
            planned.unmoved += rider.slot
            continue
        }

        own.map { it.index }.sortedDescending().forEach { layers.removeAt(it) }
        layers.addAll(at, moved)
        deviceNotes += groundEchoSentence(aspectClassOf(format).subject)
    }
}

/** The echo of [rider] drawn on the ground's side in the first color that reaches the floor, or null when no color does or a line meets what it keeps clear of. */
private fun LayoutBuilder.groundEchoOf(
    rider: RiderSpec,
    planned: SeamEchoes,
    ground: GroundColors,
    keepClear: List<Box>,
    others: List<Area>,
    product: Box?,
    at: Int
): List<Layer.Shape>? {
    for (color in groundEchoColors) {
        val lines = riderEcho(rider.copy(side = RiderPlace.GROUND, color = color), planned.line, frame)

        if (lines.size != echoLineCount)
            return null

        if (options.echoShapeRead && lines.any { !readsAsSeamShape(it, planned) })
            return null

        if (lines.any { line -> keepClear.any { meets(line, it) } || (product != null && meets(line, product)) || others.any { sharesArea(line, it) } })
            return null

        val reached = lines.all { line ->
            val ratio = contrastOver(ground.underPart(at, line), color, line.opacity)

            ratio != null && ratio >= DEVICE_FLOOR
        }

        if (reached)
            return lines
    }

    return null
}

/** Whether [line], a line of an echo, repeats the shape of the seam of [planned]: any line along a straight or a diagonal seam, and along an arc one that bulges by at least [ECHO_MIN_BULGE] of its run. */
private fun LayoutBuilder.readsAsSeamShape(line: Layer.Shape, planned: SeamEchoes): Boolean {
    if (planned.line.spec.shape != SeamKind.ARC)
        return true

    val across = if (planned.line.edge.normal.x != 0.0) line.width else line.height
    val run = if (planned.line.edge.normal.x != 0.0) line.height else line.width

    return across - echoWidth(frame) >= ECHO_MIN_BULGE * run
}

/**
 * The outlines of the visible layers of the seam's other riders, each grown by [CLEARANCE] of the short side. The wedge is not one: it is the ground itself, drawn in the ground's color over the
 * picture, and the echo lies on it by design.
 */
private fun LayoutBuilder.otherSeamLayers(rider: RiderSpec): List<Area> {
    val room = CLEARANCE * frame.u

    return layers.filterIsInstance<Layer.Shape>()
        .filter { it.visible && it.slot.orEmpty().let { slot -> slot.startsWith("rider-") && !slot.startsWith("${rider.slot}-") } }
        .map { layer ->
            val outline = shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points)

            Area(outline).apply { add(Area(BasicStroke((2 * room).toFloat()).createStrokedShape(outline))) }
        }
}

/** Whether the outline of [layer] shares any area with [other]. */
private fun sharesArea(layer: Layer.Shape, other: Area): Boolean {
    val shared = Area(shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points))
    shared.intersect(other)

    return !shared.isEmpty
}

/** The index right after the wedge and the riders the seam drew, which lie together after the picture; null when the seam drew none. */
private fun LayoutBuilder.endOfSeam(): Int? {
    val first = layers.indexOfFirst { it.slot.orEmpty().startsWith("seam-wedge-") }

    if (first < 0)
        return null

    var end = first

    while (end < layers.size && layers[end].slot.orEmpty().let { it.startsWith("seam-wedge-") || it.startsWith("rider-") })
        end++

    return end
}

/** What an echo keeps clear of, each grown by [CLEARANCE] of the short side: the lines of the words, the buttons, the logo and its plate and the badge, and, in a story, the whole boxes of what the story's own step reads. */
private fun LayoutBuilder.keepClearBoxes(): List<Box> {
    val room = CLEARANCE * frame.u
    val lines = keepClearLabeled(layers, renderContext).map { it.second }
    val plates = layers.filter { it.visible && it.slot == PLATE_SLOT }.map { layerBox(it) }
    val whole = if (inBands()) wholeBoxes() else emptyList()

    return (lines + plates + whole).map { Box(it.x - room, it.y - room, it.width + 2 * room, it.height + 2 * room) }
}

/** The whole boxes of the texts, buttons, logo, plate and badge, as the story's own step reads them. */
private fun LayoutBuilder.wholeBoxes(): List<Box> = layers
    .filter { it.visible && (it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge || it.slot == PLATE_SLOT) }
    .map { if (it is Layer.Badge) turned(layerBox(it), it.rotation) else turnedAbout(layerBox(it), it) }
