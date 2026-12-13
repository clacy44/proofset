package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bandProblem
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word

// The crossings.

private val crossesIt = Regex(": panel (\\d+) crosses it")

/**
 * The word areas of [layout] that a panel crosses, each with the number of the panel the rules name (the topmost one
 * that touches it).
 */
private fun crossings(shape: AspectClass, layout: ShapeLayout): List<Pair<WordArea, Int>> =
    wordAreas(layout).mapNotNull { word ->
        val under = underArea(where = shape.word, what = word.what, layout = layout, area = word.area)
        val sentence = (under as? Under.Problem)?.sentence ?: return@mapNotNull null
        val match = crossesIt.find(sentence) ?: return@mapNotNull null

        word to match.groupValues[1].toInt()
    }

/**
 * [start] with the panels that cross a word area mended where they can be; each panel is tried once, and one that a
 * mend reveals under it is tried in its turn. [angle] is the plan's angle in degrees, which a band's rule reads.
 */
internal fun mendCrossings(shape: AspectClass, start: ShapeLayout, angle: Int, mends: MutableList<Mend>): ShapeLayout {
    var layout = start
    val tried = mutableListOf<Panel>()
    repeat(2 * MAX_PANELS) {
        val untried = crossings(shape, layout).firstOrNull { (_, panelNumber) ->
            tried.none { it === layout.panels[panelNumber - 1] }
        }
        val (word, number) = untried ?: return layout
        tried += layout.panels[number - 1]

        mendCrossing(shape, layout, number, word, angle)?.let { made ->
            layout = made.layout
            mends += Mend(shape, MendKind.DECOR_CROSSES_WORDS, made.sentence)
        }
    }

    return layout
}

/** A corrected layout, the sentence that says what was done and the [panel] that was changed in it. */
private class Made(
    val layout: ShapeLayout,
    val sentence: String,
    val panel: Panel
)

/**
 * The correction of panel [number] of [layout], which crosses [word]: behind the plain panel that already holds the
 * area, or trimmed or moved. Null for a panel that holds words of its own, when no correction of at most
 * [MAX_MEND_CELLS] cells keeps the panel off every word area it touches, and when the corrected layout would still have
 * the panel crossing a word area or would leave a word area on a fault it was not on before. Another panel that crosses
 * [word] too is not this panel's fault: it is mended in its turn.
 */
private fun mendCrossing(shape: AspectClass, layout: ShapeLayout, number: Int, word: WordArea, angle: Int): Made? {
    val panel = layout.panels[number - 1]

    if (wordAreas(layout).any { panel.area.holds(it.area) })
        return null

    val before = underFaults(shape, layout)
    val settles = { made: Made ->
        val crossesNone = crossings(shape, made.layout).none { (_, panelNumber) ->
            made.layout.panels[panelNumber - 1] === made.panel
        }
        crossesNone && before.containsAll(underFaults(shape, made.layout))
    }

    return behindHolder(shape, layout, number, word)?.takeIf(settles) ?: trimmed(shape, layout, number, angle, settles)
}

/**
 * Panel [number] listed just before the topmost plain panel that holds [word], with that panel's layer, so that it
 * passes behind it; null when no panel holds the area.
 */
private fun behindHolder(shape: AspectClass, layout: ShapeLayout, number: Int, word: WordArea): Made? {
    val panel = layout.panels[number - 1]
    val holders = layout.panels
        .withIndex()
        .filter { (i, other) -> i != number - 1 && other.isPlain() && other.area.holds(word.area) }
    val holder = holders.maxWithOrNull(compareBy({ it.value.overPicture }, { it.index })) ?: return null

    val rest = layout.panels.filterIndexed { i, _ -> i != number - 1 }
    val at = rest.indexOfFirst { it === holder.value }
    val moved = panel.copy(overPicture = holder.value.overPicture)
    val side = if (moved.overPicture) "over" else "behind"
    val layer = if (moved.overPicture == panel.overPicture) "" else ", drawn $side the picture as that panel is,"
    val holding = holder.index + 1
    val reordered = buildList {
        addAll(rest.take(at))
        add(moved)
        addAll(rest.drop(at))
    }
    val sentence = "${shape.word}: panel $number crossed the ${word.what}, which panel $holding already holds; it is now listed just before panel $holding$layer so that it passes behind it."

    return Made(layout.copy(panels = reordered), sentence, moved)
}

/** The sides of a panel that may be trimmed to keep off the words. */
private enum class Edge { LEFT, RIGHT, TOP, BOTTOM }

/** A cut of [cells] cells at [edge] of a panel. */
private class Cut(
    val edge: Edge,
    val cells: Int
) {

    /** The area with [edge] moved in by [cells]; it may have no width or height left. */
    fun trim(area: Area): Area = when (edge) {
        Edge.LEFT -> Area(x = area.x + cells, y = area.y, w = area.w - cells, h = area.h)
        Edge.RIGHT -> area.copy(w = area.w - cells)
        Edge.TOP -> Area(x = area.x, y = area.y + cells, w = area.w, h = area.h - cells)
        Edge.BOTTOM -> area.copy(h = area.h - cells)
    }

    /** The whole area moved by [cells] away from the words. */
    fun move(area: Area): Area = when (edge) {
        Edge.LEFT -> area.copy(x = area.x + cells)
        Edge.RIGHT -> area.copy(x = area.x - cells)
        Edge.TOP -> area.copy(y = area.y + cells)
        Edge.BOTTOM -> area.copy(y = area.y - cells)
    }
}

/**
 * How far [area] reaches into [word] from the side of [edge], in cells; null when that edge of [area] does not lie
 * inside [word].
 */
private fun depth(edge: Edge, area: Area, word: Area): Int? = when (edge) {
    Edge.LEFT -> (word.right - area.x).takeIf { area.x >= word.x && area.x < word.right }
    Edge.RIGHT -> (area.right - word.x).takeIf { area.right <= word.right && area.right > word.x }
    Edge.TOP -> (word.bottom - area.y).takeIf { area.y >= word.y && area.y < word.bottom }
    Edge.BOTTOM -> (area.bottom - word.y).takeIf { area.bottom <= word.bottom && area.bottom > word.y }
}

/**
 * The cuts of at most [MAX_MEND_CELLS] cells that take [area] off every one of the [words] it shares cells with, the
 * shallowest first.
 */
private fun cutsFor(area: Area, words: List<Area>): List<Cut> {
    val shared = words.filter { area.shares(it) }

    if (shared.isEmpty())
        return emptyList()

    return Edge.entries.mapNotNull { edge ->
        val deepest = shared.maxOf { depth(edge, area, it) ?: return@mapNotNull null }
        Cut(edge, deepest).takeIf { it.cells in 1..MAX_MEND_CELLS }
    }.sortedBy { it.cells }
}

/**
 * Panel [number] trimmed on the side that touches the words by the overlap, or, when that would break its band rule,
 * moved by the same amount; the shallowest cut that [settles] is the one taken. A cut or move that leaves the panel on
 * any word area is not taken. Null when none does.
 */
private fun trimmed(shape: AspectClass, layout: ShapeLayout, number: Int, angle: Int, settles: (Made) -> Boolean): Made? {
    val panel = layout.panels[number - 1]

    for (cut in cutsFor(panel.area, wordAreas(layout).map { it.area })) {
        val trim = cut.trim(panel.area)
        val trimmedPanel = panel.copy(area = trim)
        val fits = trim.w >= 1 && trim.h >= 1
        val trimOk = fits && (bandProblem(shape, number, panel, angle) != null || bandProblem(shape, number, trimmedPanel, angle) == null)
        val area = if (trimOk) trim else cut.move(panel.area)

        if (!inPanelRange(area))
            continue

        val changed = panel.copy(area = area)

        if (wordAreas(layout).any { changed.area.shares(it.area) })
            continue

        val replaced = layout.panels.mapIndexed { index, other -> if (index == number - 1) changed else other }
        val candidate = layout.copy(panels = replaced)

        val how = if (trimOk) {
            "its ${cut.edge.name.lowercase()} edge is moved in by ${cells(cut.cells)}"
        } else {
            "it is moved ${cells(cut.cells)} away from them, because trimming it would leave nothing of it or break its band rule"
        }

        val made = Made(candidate, "${shape.word}: panel $number crossed the words by ${cells(cut.cells)}; $how.", changed)

        if (settles(made))
            return made
    }

    return null
}
