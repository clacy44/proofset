package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.brand
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.round4
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import kotlin.math.min
import kotlin.math.roundToInt

// The texture marks of the plan language: a panel of one of these words stands for many small shapes (dots, hatch
// lines, rays, chevrons) and not for one. The studio draws only the marks that keep off the words, the button, the
// badge, the logo's corner and the product, and a mark is never a reason to refuse a plan (PlanRules.kt).

/** The nine texture marks: dots, hatch, perforation, barcode, rays, rule, cornerMarks, chevrons and brush. */
internal val MARK_WORDS: Set<PanelShape> = setOf(
    PanelShape.DOTS,
    PanelShape.HATCH,
    PanelShape.PERFORATION,
    PanelShape.BARCODE,
    PanelShape.RAYS,
    PanelShape.RULE,
    PanelShape.CORNER_MARKS,
    PanelShape.CHEVRONS,
    PanelShape.BRUSH
)

/**
 * True for a texture mark: it draws many small shapes, none of which may lie on the words or the product, and it never
 * counts as covering the picture.
 */
internal val PanelShape.isMark: Boolean get() = this in MARK_WORDS

/**
 * The most decoration shapes one shape layout may hold: the cap that the template check (Templates.kt) holds every
 * layout to.
 */
internal const val MAX_LAYOUT_SHAPES = 32

/** The most small shapes one mark panel is made of before the studio keeps off the words. */
internal const val MAX_MARK_SHAPES = 16

private val markSlotPattern = Regex("panel-\\d+-m\\d+")

/** The slot of the small shape [k] (from 1) of the mark panel [number]; the same name every time. */
internal fun markSlot(number: Int, k: Int): String = "panel-$number-m$k"

/** True when [slot] is the slot of a small shape of a mark panel. */
internal fun isMarkSlot(slot: String?): Boolean = slot != null && markSlotPattern.matches(slot)

/**
 * The areas that no mark may touch in [layout] of the family [type]: the words, the legal line, the button's own area,
 * the badge's cells (where the engine draws it, see [badgeCells]) and the logo's corner.
 */
private fun keepOut(layout: ShapeLayout, type: PlanType, shape: AspectClass): List<Area> =
    listOfNotNull(
        layout.text.area,
        layout.legal.area,
        layout.button.area,
        layout.badge?.let { badgeCells(it, shape) },
        logoCells(type, shape, layout.logo)
    )

/**
 * Whether the cell lies wholly under an opaque rect or rounded panel among [earlier] that is drawn over the picture, so
 * that a mark drawn on top of it lies on that panel and not on the photograph. The four corner cells of a rounded panel
 * do not count, because its corners are cut away.
 */
private fun covered(cell: Area, earlier: List<Panel>): Boolean = earlier.any { panel ->
    val plain = panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED
    val area = panel.area
    val inside = cell.x >= area.x && cell.y >= area.y && cell.x + 1 <= area.x + area.w && cell.y + 1 <= area.y + area.h
    val onSide = cell.x == area.x || cell.x == area.x + area.w - 1
    val onEnd = cell.y == area.y || cell.y == area.y + area.h - 1
    val corner = panel.shape == PanelShape.ROUNDED && onSide && onEnd

    plain && panel.overPicture && panel.opacity == MAX_OPACITY && inside && !corner
}

/**
 * Whether the mark of the panel at [index] of [layout] may draw [part]: its reach lies wholly on the artboard and
 * shares no cell with an area of [keepOut], and, when the mark is drawn over the picture, no cell of the picture's area
 * that is not under an opaque panel drawn over the picture before it.
 */
private fun keeps(part: MarkPart, index: Int, layout: ShapeLayout, keepOut: List<Area>): Boolean {
    if (!part.reach.onArtboard())
        return false

    val cells = part.reach.cells()

    if (cells.any { cell -> keepOut.any { it.shares(cell) } })
        return false

    val picture = layout.picture?.area

    if (picture == null || !layout.panels[index].overPicture)
        return true

    val earlier = layout.panels.take(index)

    return cells.none { cell -> picture.shares(cell) && !covered(cell, earlier) }
}

/** The shapes the plain panels of [panels] compile to: three for arcs, one for every other word that is not a mark. */
private fun plainShapes(panels: List<Panel>): Int = panels.filter { !it.shape.isMark }.sumOf { if (it.shape == PanelShape.ARCS) 3 else 1 }

/**
 * How many small shapes each mark may keep when [counts] are what each wants and [budget] shapes remain: no mark gets
 * more than it wants, every mark that wants more than the others gets the same share of the budget (the highest level
 * the budget pays for), and the few shapes that level leaves go one each to the earliest marks that want more. The sum
 * is [budget], or everything the marks want when that is less.
 */
internal fun shareOut(counts: List<Int>, budget: Int): List<Int> {
    var level = 0
    val widest = counts.maxOrNull() ?: 0

    while (level < widest && counts.sumOf { min(it, level + 1) } <= budget)
        level++

    val given = counts.map { min(it, level) }.toMutableList()
    var left = budget - given.sum()

    for (i in counts.indices) {
        if (left > 0 && counts[i] > given[i]) {
            given[i]++
            left--
        }
    }

    return given
}

/**
 * [parts] thinned to [count] of them, evenly along the list, so that both ends stay; the whole list when [count] is at
 * least its size.
 */
internal fun <T> thinned(parts: List<T>, count: Int): List<T> = when {
    count >= parts.size -> parts
    count <= 0 -> emptyList()
    count == 1 -> listOf(parts[(parts.size - 1) / 2])
    else -> (0 until count).map { parts[((it * (parts.size - 1).toDouble()) / (count - 1)).roundToInt()] }
}

/**
 * The small shapes of the mark panel [number] in the artboard shape [shape]: [panel]'s area filled with the pattern its
 * word names, in [panel]'s color and opacity, with the ones that would touch the words, the button, the badge, the
 * logo's corner or the product left out. [line] is the width of a line in the plan's type set; a rule and the arms of
 * cornerMarks are that thick. Every mark of [layout] is worked out together, so that the layout stays at
 * [MAX_LAYOUT_SHAPES] shapes: a mark that would take more than its share is thinned evenly. A [panel] that is not at
 * place [number] of [layout] is taken as the last of the panels before it. The same arguments give the same shapes.
 */
internal fun markShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    layout: ShapeLayout,
    type: PlanType,
    line: String
): List<ShapeSpec> {
    val atPlace = layout.panels.getOrNull(number - 1) == panel
    val placed = if (atPlace) layout else layout.copy(panels = layout.panels.take(number - 1) + panel)
    val own = if (atPlace) number - 1 else placed.panels.lastIndex
    val aspect = nominalAspect(shape)
    val out = keepOut(placed, type, shape)

    val marks = placed.panels.withIndex().filter { it.value.shape.isMark }
    val kept = marks.map { (i, markPanel) ->
        val all = partsOf(markPanel.shape, MarkFrame(markPanel.area, aspect, line))
        val left = all.filter {
            keeps(
                part = it,
                index = i,
                layout = placed,
                keepOut = out
            )
        }

        if (left.size < min(minimumParts.getValue(markPanel.shape), all.size)) emptyList() else left
    }
    val shares = shareOut(kept.map { it.size }, MAX_LAYOUT_SHAPES - plainShapes(placed.panels))
    val mine = marks.indexOfFirst { it.index == own }

    return thinned(kept[mine], shares[mine]).mapIndexed { i, part ->
        ShapeSpec(
            slot = markSlot(number, i + 1),
            name = "Panel $number mark ${i + 1}",
            shape = part.kind,
            box = part.box,
            points = part.points,
            fill = FillSpec(color = brand(panel.color)),
            aboveHero = panel.overPicture,
            opacity = round4(panel.opacity / 100.0 * part.opacity)
        )
    }
}
