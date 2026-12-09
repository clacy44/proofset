package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.panelAreaLimits
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** A place the words sit in: [what] names it as the sentences of the rules do. */
internal class WordArea(
    val what: String,
    val area: Area
)

/** The text area, the legal area and a button's own area of [layout], in the order the rules judge them. */
internal fun wordAreas(layout: ShapeLayout): List<WordArea> =
    listOfNotNull(
        WordArea("text area", layout.text.area),
        WordArea("legal area", layout.legal.area),
        layout.button.area?.let { WordArea("button area", it) }
    )

internal val Area.right: Int get() = x + w

internal val Area.bottom: Int get() = y + h

/** True when this area holds the whole of [other]. */
internal fun Area.holds(other: Area) = x <= other.x && y <= other.y && right >= other.right && bottom >= other.bottom

/**
 * True when the panel is a plain opaque block of a color that has text on it: a rect or a rounded panel at full
 * opacity that is not the secondary color.
 */
internal fun Panel.isPlain(): Boolean =
    (shape == PanelShape.RECT || shape == PanelShape.ROUNDED) && opacity == MAX_OPACITY && color != Role.SECONDARY

/**
 * True when the area is one the bounds rule accepts for a panel: every number in its range and at least one cell of it
 * on the artboard.
 */
internal fun inPanelRange(area: Area): Boolean {
    val limits = panelAreaLimits
    val cols = minOf(area.right, GRID) - maxOf(area.x, 0)
    val rows = minOf(area.bottom, GRID) - maxOf(area.y, 0)
    val inRange = area.x in limits.x && area.y in limits.y && area.w in limits.w && area.h in limits.h

    return inRange && cols >= limits.visibleCols && rows >= limits.visibleRows
}

internal fun cells(count: Int) = if (count == 1) "1 cell" else "$count cells"

/**
 * The names of the word areas of [layout] that sit on something the rules refuse (a crossing panel, the picture, a
 * see-through panel).
 */
internal fun underFaults(shape: AspectClass, layout: ShapeLayout): Set<String> = wordAreas(layout)
    .filter { underArea(where = shape.word, what = it.what, layout = layout, area = it.area) is Under.Problem }
    .map { it.what }
    .toSet()
