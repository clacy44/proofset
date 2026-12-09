package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.coversCell
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word

// The cover of the picture.

private val coverFault = Regex("picture: .*cover \\d+ percent of it")

/**
 * True when the rules, run on [layout] as the shape [shape] of [plan], say that the panels over the picture cover more
 * of it than they allow.
 */
private fun coversTooMuch(plan: LayoutPlan, shape: AspectClass, layout: ShapeLayout): Boolean =
    shapeProblems(plan, shape, layout).any { coverFault.containsMatchIn(it) }

/**
 * The sentences the written rules give for the shape [shape] when [layout] is its layout in [plan]. The other shapes
 * are those of the built-in plan of the family, which pass every check, so a sentence of the shape is one the rules
 * would give for it in any plan; the rules end early at a bounds fault, and then only that is said.
 */
private fun shapeProblems(plan: LayoutPlan, shape: AspectClass, layout: ShapeLayout): List<String> {
    val clean = builtInPlan(plan.type.name.lowercase()) ?: return emptyList()

    return checkPlan(clean.with(shape, layout)).filter { it.startsWith(shape.word + " ") }
}

/**
 * [layout] with panels over the picture put behind it, when the ones over it cover more than half of it: those that
 * share no cell with a word area and cover the picture, the one that covers most of it first, one at a time until the
 * fault is gone. When all of them together do not clear it, the layout is left as it was.
 */
internal fun mendCover(
    plan: LayoutPlan,
    shape: AspectClass,
    layout: ShapeLayout,
    mends: MutableList<Mend>
): ShapeLayout {
    val picture = layout.picture ?: return layout
    if (!coversTooMuch(plan, shape, layout)) return layout

    val words = wordAreas(layout)
    val candidates = layout.panels
        .withIndex()
        .filter { (_, panel) ->
            val overPicture = panel.overPicture && !panel.shape.isMark && !panel.shape.isLine
            overPicture && panel.opacity >= MIN_COVER_OPACITY && words.none { panel.area.shares(it.area) }
        }
        .sortedByDescending { (_, panel) -> coveredCells(panel, picture.area) }

    var trial = layout
    val moved = mutableListOf<Int>()
    for ((index, _) in candidates) {
        val behind = trial.panels.mapIndexed { i, panel -> if (i == index) panel.copy(overPicture = false) else panel }
        trial = trial.copy(panels = behind)
        moved += index + 1

        if (!coversTooMuch(plan, shape, trial)) {
            mends += moved.map {
                Mend(
                    shape,
                    MendKind.DECOR_OVER_PICTURE,
                    "${shape.word}: panel $it now lies behind the picture, so the panels over the picture cover no " +
                        "more than half of it."
                )
            }
            return trial
        }
    }

    return layout
}

/** How many cells of [picture] the panel covers as the cover rule counts them. */
private fun coveredCells(panel: Panel, picture: Area): Int = (0 until GRID).sumOf { y ->
    (0 until GRID).count { x ->
        val cell = Area(x = x, y = y, w = 1, h = 1)
        picture.shares(cell) && panel.coversCell(cell)
    }
}

// The button.

/** [layout] with its button drawn in the other color when it is drawn in the color it sits on. */
internal fun mendButton(shape: AspectClass, layout: ShapeLayout, mends: MutableList<Mend>): ShapeLayout {
    val area = layout.button.area ?: layout.text.area
    val underButton = underArea(where = shape.word, what = "button area", layout = layout, area = area)
    val under = underButton as? Under.Color ?: return layout
    val color = layout.button.color
    if (under.role.name != color.name) return layout

    val other = if (color == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
    mends += Mend(
        shape,
        MendKind.BUTTON_COLOR,
        "${shape.word}: the button was ${color.name.lowercase()}, the color it sits on; it is now " +
            "${other.name.lowercase()}."
    )

    return layout.copy(button = layout.button.copy(color = other))
}
