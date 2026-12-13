package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.cells
import io.github.clacy44.creative.pipeline.template.plan.mend.holds
import io.github.clacy44.creative.pipeline.template.plan.mend.isPlain
import io.github.clacy44.creative.pipeline.template.plan.mend.wordAreas
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The opacities, in percent, a panel is faded to, in turn. */
private val panelFadeSteps = listOf(60, 40)

/** The opacity, in percent, a panel that covers the product is faded to: under 80 percent it does not hide (PictureOutlines.kt). */
private const val PANEL_FADE_FOR_COVER = 60

/**
 * The steps, in the order the ladder takes them, that mend panel number [index] of [layout] (counted from 0) of the
 * shape [shape], a panel of a stored or revised plan (a mark is never the ladder's, and neither is a panel that holds
 * words). [awayFrom] is the place the panel is slid away from first: the words for a fault of the words, the picture's
 * window for the product. For the ground under the words: fade (to 60, then 40), slide by one cell and by two off the
 * words, list the panel behind the plain panel that holds the words, and take it out. For the product: slide by one cell
 * and by two off it, fade to 60 (a cover only: a line counts at any opacity), lay the panel behind the picture, and take
 * it out. For a thin strip that shows: lay the panel behind the picture, and take it out.
 */
internal fun panelRungs(shape: AspectClass, layout: ShapeLayout, index: Int, fault: LadderFault, awayFrom: Area?): List<Rung> {
    val panel = layout.panels[index]
    val words = wordAreas(layout).map { it.area }

    if (panel.shape.isMark || words.any { panel.area.holds(it) })
        return emptyList()

    val change = PanelChange(shape, layout, index, fault)
    val keepOff = if (fault == LadderFault.WORDS || words.none { panel.area.shares(it) }) words else emptyList()
    val slides = cellMoves(panel.area, keepOff, awayFrom).map { change.slide(it) }

    return when (fault) {
        LadderFault.WORDS -> change.fades(panelFadeSteps) + slides + listOfNotNull(change.behindHolder()) + change.removal()
        LadderFault.COVER -> slides + change.fadeForCover() + listOfNotNull(change.behindPicture()) + change.removal()
        LadderFault.LINE -> slides + listOfNotNull(change.behindPicture()) + change.removal()
        LadderFault.LEFTOVER -> listOfNotNull(change.behindPicture()) + change.removal()
        LadderFault.EDGE, LadderFault.NEAR_WORDS -> emptyList()
    }
}

/** The part of a shape's layout that one panel's steps change, with the words they are written in. */
private class PanelChange(
    val shape: AspectClass,
    val layout: ShapeLayout,
    val index: Int,
    val fault: LadderFault
) {

    val panel: Panel = layout.panels[index]

    private val name = "${shape.word}: panel ${index + 1}"

    private fun with(changed: Panel): ShapeLayout {
        val panels = layout.panels.mapIndexed { i, own -> if (i == index) changed else own }

        return layout.copy(panels = panels)
    }

    fun slide(move: CellMove) = Rung(
        MendKind.PANEL_SLID,
        with(panel.copy(area = move.area)),
        "$name was moved ${cells(move.cells)} ${move.direction}, so that it ${fault.effect()}."
    )

    fun fades(steps: List<Int>): List<Rung> = steps
        .filter { it < panel.opacity }
        .map { fade(it) }

    fun fadeForCover(): List<Rung> = if (panel.shape.isLine) emptyList() else fades(listOf(PANEL_FADE_FOR_COVER))

    private fun fade(to: Int) = Rung(
        MendKind.PANEL_FADED,
        with(panel.copy(opacity = to.coerceAtLeast(MIN_OPACITY))),
        "$name was made fainter, from ${panel.opacity} to $to percent opaque, so that it ${fault.effect()}."
    )

    /** The panel listed just before the topmost plain panel that holds a word area, so that it passes behind it. */
    fun behindHolder(): Rung? {
        val words = wordAreas(layout).map { it.area }
        val holder = layout.panels
            .withIndex()
            .filter { (i, other) -> i != index && other.isPlain() && words.any { other.area.holds(it) } }
            .maxWithOrNull(compareBy({ it.value.overPicture }, { it.index }))

        if (holder == null || isBehind(holder.value, holder.index))
            return null

        val moved = panel.copy(overPicture = holder.value.overPicture)
        val rest = layout.panels.filterIndexed { i, _ -> i != index }
        val at = rest.indexOfFirst { it === holder.value }
        val reordered = rest.take(at) + moved + rest.drop(at)

        return Rung(
            MendKind.DECOR_CROSSES_WORDS,
            layout.copy(panels = reordered),
            "$name is now listed just before panel ${holder.index + 1}, which holds the words, so that it passes behind it and the words keep their ground."
        )
    }

    /** Whether the panel is drawn under [holder], which is at place [at] in the list: in a layer below it, or earlier in its own. */
    private fun isBehind(holder: Panel, at: Int): Boolean =
        if (panel.overPicture == holder.overPicture) index < at else !panel.overPicture

    /** The panel drawn behind the picture; null when it is behind already. */
    fun behindPicture(): Rung? {
        if (!panel.overPicture)
            return null

        return Rung(
            MendKind.DECOR_OVER_PICTURE,
            with(panel.copy(overPicture = false)),
            "$name now lies behind the picture, so that it ${fault.effect()}."
        )
    }

    fun removal() = Rung(
        MendKind.PANEL_REMOVED,
        layout.copy(panels = layout.panels.filterIndexed { i, _ -> i != index }),
        "$name was taken out because it ${fault.persists()}."
    )
}
