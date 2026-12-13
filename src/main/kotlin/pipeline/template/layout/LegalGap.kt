package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The sentence that says the legal line was set lower so that it stands further under the button. */
internal const val POLISH_LEGAL_NOTE = "The legal line is set lower, so that it stands further under the button."

/** The sentence that says the button was set higher so that the legal line stands further under it. */
internal const val POLISH_BUTTON_NOTE = "The button is set higher, so that the legal line stands further under it."

/** The sentence that says the subheadline was set in a narrower box so that its last line is not a single word. */
internal const val POLISH_SUB_NOTE = "The subheadline is set in a narrower box, so that its last line is not a single word."

/** px: how far a box may differ from another and still be the same box: the rounding of a placed layer. */
private const val SAME_BOX = 0.5

/** px: what is left between the legal line moved down and the box under it. */
private const val BELOW_CLEARANCE = 2.0

/** px: the least that is left between the button moved up and the words above it. */
private const val ABOVE_CLEARANCE = 8.0

/**
 * Keeps the legal line of a directed design at least [FOLLOW_GAP_FLOOR_PX] under the button above it. A layout that gives the two areas that touch, or a column that
 * squeezes its gaps, leaves the legal line a few px under the button; where the safe area and the boxes under the legal line leave room, the legal line moves down by the
 * shortfall, and by as much as the room allows where they leave less; what is still short is taken by moving the button up, as far as [ABOVE_CLEARANCE] px under the
 * words above it allow. The boxes the copy keeps are moved with them.
 */
internal fun LayoutBuilder.keepLegalApartFromButton() {
    if (!template.directed || !options.polishWords)
        return

    val button = layers.firstOrNull { it is Layer.Cta } ?: return
    val index = layers.indexOfFirst { it is Layer.Text && it.slot == "legal" }

    if (index < 0)
        return

    val legal = layers[index] as Layer.Text
    val under = legal.y >= button.y + button.height - SAME_BOX && legal.x < button.x + button.width && button.x < legal.x + legal.width
    val shortfall = FOLLOW_GAP_FLOOR_PX - (legal.y - (button.y + button.height))

    if (!under || shortfall <= 0.0)
        return

    val own = Box(
        x = legal.x,
        y = legal.y,
        width = legal.width,
        height = legal.height
    )
    val room = frame.safe.y + frame.safe.height - (own.y + own.height)
    val below = copyBoxes
        .filter { it.y >= own.y + own.height - SAME_BOX && it.x < own.x + own.width && own.x < it.x + it.width && !(abs(it.y - own.y) < SAME_BOX) }
        .minOfOrNull { it.y - (own.y + own.height) - BELOW_CLEARANCE }
    val move = max(0.0, min(shortfall, min(room, below ?: room)))
    var legalNow = legal

    if (move > 0.0) {
        legalNow = legal.copy(y = legal.y + move)
        layers[index] = legalNow
        movedBox(own, own.y + move)
    }

    raiseButton(button, FOLLOW_GAP_FLOOR_PX - (legalNow.y - (button.y + button.height)))
}

/** Moves the box the copy keeps that is [was] to [y]. */
private fun LayoutBuilder.movedBox(was: Box, y: Double) {
    val at = copyBoxes.indexOfFirst { abs(it.x - was.x) < SAME_BOX && abs(it.y - was.y) < SAME_BOX && abs(it.height - was.height) < SAME_BOX }

    if (at >= 0)
        copyBoxes[at] = copyBoxes[at].copy(y = y)
}

/** The button moved up by [shortfall], when it is still positive, as far as the words above it leave [ABOVE_CLEARANCE] px. */
private fun LayoutBuilder.raiseButton(button: Layer, shortfall: Double) {
    val index = layers.indexOf(button)

    if (shortfall <= 0.0 || index < 0 || button !is Layer.Cta)
        return

    val own = Box(
        x = button.x,
        y = button.y,
        width = button.width,
        height = button.height
    )
    val above = copyBoxes
        .filter { it.y + it.height <= own.y + SAME_BOX && it.x < own.x + own.width && own.x < it.x + it.width && !(abs(it.y - own.y) < SAME_BOX) }
        .maxOfOrNull { it.y + it.height }
    val space = own.y - (above?.plus(ABOVE_CLEARANCE) ?: frame.safe.y)
    val up = min(shortfall, space)

    if (up <= 0.0)
        return

    layers[index] = button.copy(y = button.y - up)
    movedBox(own, own.y - up)
}

/** Whether the legal line of [document] stands under its button nearer than [FOLLOW_GAP_FLOOR_PX], or a subheadline ends on one word: the two things polishing the words mends. */
internal fun needsPolish(document: CreativeDocument, context: RenderContext): Boolean {
    val button = document.layers.firstOrNull { it is Layer.Cta }
    val legal = document.layers.firstOrNull { it.slot == "legal" }
    val gap = if (button != null && legal != null) legal.y - (button.y + button.height) else null

    if (gap != null && gap >= -SAME_BOX && gap < FOLLOW_GAP_FLOOR_PX - SAME_BOX && legal!!.x < button!!.x + button.width && button.x < legal.x + legal.width)
        return true

    val sub = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" } ?: return false
    val widths = measureLayer(sub, context).text?.lineWidths.orEmpty()

    return endsOnOneWord(sub, widths, context)
}
