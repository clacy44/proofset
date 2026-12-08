package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.Side
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargedWindow

// The studio's corrections of near misses. A correction is made only when the plan would otherwise be refused for that
// fault; it moves at most two cells or one layering flag, adds nothing and removes nothing, and the corrected plan is
// judged by every check again. A panel that holds words is never touched, and a fault that needs more than a small move
// (a crossing three cells deep, a panel that cannot keep off the words) is left to the model.

/** What kind of fault a correction mended. */
enum class MendKind { NAME, BUTTON_COLOR, DECOR_CROSSES_WORDS, DECOR_OVER_PICTURE, WINDOW_SIZE, WINDOW_CUT, WINDOW_MARGIN, FILL }

/**
 * One correction: the [shape] it was made in (null for the name), what [kind] of fault it mended and a [sentence] that
 * says what was changed.
 */
data class Mend(
    val shape: AspectClass?,
    val kind: MendKind,
    val sentence: String
)

/**
 * A plan the studio corrected: [accepted] is the corrected plan, which passed the written rules and compiled, and
 * [mends] says what was changed.
 */
class MendedPlan(
    val accepted: AcceptedPlan,
    val mends: List<Mend>
)

/**
 * The most cells a decoration is trimmed or moved by to keep off the words; a crossing deeper than this is left to the
 * model.
 */
internal const val MAX_MEND_CELLS = 2

/**
 * [plan] with the faults of the written rules that are near misses corrected, and the corrections made: a name or an
 * idea that is too long is cut at a word; a panel that crosses a word area is listed behind the plain panel that
 * already holds the area, or trimmed (or, when that breaks its band rule, moved) by at most [MAX_MEND_CELLS] cells;
 * panels over the picture that share no cell with the words are put behind it when the ones over it cover more than
 * half of it; a button drawn in the color it sits on is drawn in the other color. The same plan and no corrections
 * when it has no such fault. The caller runs every check again on the plan returned.
 */
fun mendPlan(plan: LayoutPlan): Pair<LayoutPlan, List<Mend>> {
    val (named, nameMends) = mendNames(plan)
    val shapes = planShapes.map { shape -> shape to mendShape(named, shape) }
    val mends = nameMends + shapes.flatMap { it.second.mends }
    if (mends.isEmpty()) return plan to emptyList()
    val layouts = shapes.fold(named.layouts) { layouts, (shape, made) -> layouts.with(shape, made.layout) }
    return named.copy(layouts = layouts) to mends
}

/**
 * The plan [accepted] with the faults of its pictures that are near misses corrected, or null when there is none or the
 * corrected plan does not pass the written rules and compile. Takes what [enlargeToSizeFloor] takes, so that the loop
 * may call one in place of the other. Two kinds of fault are mended, shape by shape: a panel over the picture that
 * covers the product or whose line crosses it is put behind the picture, one panel at a time (a panel that holds words,
 * or shares a cell with them, is never moved), and the shape is kept only when the fault is gone; a window that draws
 * the product under the size floor, cuts it or leaves it too near an edge grows into the room the plan leaves free, on
 * the sides the fault names (every free side for the size floor), and the shape is kept only when the fault is gone and
 * no other kind has come in. a button whose color is the color under it is drawn in the other color, and the shape
 * is kept only when the fault is gone. A shape that cannot be mended is left as it was. The caller runs every check
 * again on the plan returned.
 */
fun mendPictures(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): MendedPlan? {
    val job = PictureJob(formats, content, tokens, fonts, pictures)
    val findings = job.findings(accepted.template)
    var current = accepted
    val mends = mutableListOf<Mend>()
    for (shape in findings.map { it.shape }.distinct()) {
        val mine = findings.filter { it.shape == shape }
        mendLayering(job, current, shape, mine)?.let { current = it.accepted; mends += it.mends }
        mendPictureButton(job, current, shape, mine)?.let { current = it.accepted; mends += it.mends }
        mendWindow(job, current, shape)?.let { current = it.accepted; mends += it.mends }
    }
    return if (mends.isEmpty()) null else MendedPlan(job.fitted(current), mends)
}

// The names.

/** [plan] with a name or idea that is too long cut at a word, and the corrections. */
private fun mendNames(plan: LayoutPlan): Pair<LayoutPlan, List<Mend>> {
    val name = plan.name.takeIf { it.length > MAX_NAME_LENGTH }?.let { cutAtWord(it, MAX_NAME_LENGTH) }
    val idea = plan.idea.takeIf { it.length > MAX_IDEA_LENGTH }?.let { cutAtWord(it, MAX_IDEA_LENGTH) }
    val mends = listOfNotNull(
        name?.let { Mend(null, MendKind.NAME, "The name had ${plan.name.length} characters; it is cut at a word to \"$it\", which has ${it.length}.") },
        idea?.let { Mend(null, MendKind.NAME, "The idea had ${plan.idea.length} characters; it is cut at a word to ${it.length}.") }
    )
    return plan.copy(name = name ?: plan.name, idea = idea ?: plan.idea) to mends
}

/**
 * [text] cut to at most [max] characters at the end of a word: at the last space within [max] characters, with the
 * spaces and signs that join words (and the commas) taken off the end. A text whose first [max] characters hold no
 * space is cut at [max].
 */
internal fun cutAtWord(text: String, max: Int): String {
    if (text.length <= max) return text
    val space = text.substring(0, max + 1).lastIndexOf(' ')
    val cut = text.substring(0, if (space > 0) space else max)
    return cut.trimEnd { it.isWhitespace() || it in ",;:-&'" }.ifEmpty { cut.trim() }
}

// The shapes.

private class ShapeMend(
    val layout: ShapeLayout,
    val mends: List<Mend>
)

/**
 * One shape of [plan] with its crossings, its cover of the picture and its button color mended, in that order, so that
 * each is judged on what the one before left.
 */
private fun mendShape(plan: LayoutPlan, shape: AspectClass): ShapeMend {
    val mends = mutableListOf<Mend>()
    val start = checkNotNull(plan.layouts[shape])
    val crossed = mendCrossings(shape, start, mends)
    val covered = mendCover(plan, shape, crossed, mends)
    val colored = mendButton(shape, covered, mends)
    return ShapeMend(colored, mends)
}

/**
 * These layouts with [layout] as the layout of [shape]; the wide and strip shapes are not the plan's to write, so they
 * change nothing.
 */
internal fun PlanLayouts.with(shape: AspectClass, layout: ShapeLayout): PlanLayouts = when (shape) {
    AspectClass.SKYSCRAPER -> copy(skyscraper = layout)
    AspectClass.TALL -> copy(tall = layout)
    AspectClass.PORTRAIT -> copy(portrait = layout)
    AspectClass.SQUARE -> copy(square = layout)
    AspectClass.LANDSCAPE -> copy(landscape = layout)
    AspectClass.WIDE, AspectClass.STRIP -> this
}

private fun LayoutPlan.with(shape: AspectClass, layout: ShapeLayout): LayoutPlan = copy(
    layouts = layouts.with(shape, layout)
)

/** A place the words sit in: [what] names it as the sentences of the rules do. */
private class WordArea(
    val what: String,
    val area: Area
)

/** The text area, the legal area and a button's own area of [layout], in the order the rules judge them. */
private fun wordAreas(layout: ShapeLayout): List<WordArea> =
    listOfNotNull(
        WordArea("text area", layout.text.area),
        WordArea("legal area", layout.legal.area),
        layout.button.area?.let { WordArea("button area", it) }
    )

private val Area.right: Int get() = x + w

private val Area.bottom: Int get() = y + h

/** True when this area holds the whole of [other]. */
private fun Area.holds(other: Area) = x <= other.x && y <= other.y && right >= other.right && bottom >= other.bottom

/**
 * True when the panel is a plain opaque block of a color that has text on it: a rect or a rounded panel at full
 * opacity that is not the secondary color.
 */
private fun Panel.isPlain(): Boolean = (shape == PanelShape.RECT || shape == PanelShape.ROUNDED) && opacity == MAX_OPACITY && color != Role.SECONDARY

/**
 * True when the area is one the bounds rule accepts for a panel: every number in its range and at least one cell of it
 * on the artboard.
 */
private fun inPanelRange(area: Area): Boolean {
    val limits = panelAreaLimits
    val cols = minOf(area.right, GRID) - maxOf(area.x, 0)
    val rows = minOf(area.bottom, GRID) - maxOf(area.y, 0)
    return area.x in limits.x && area.y in limits.y && area.w in limits.w && area.h in limits.h && cols >= limits.visibleCols && rows >= limits.visibleRows
}

private fun cells(count: Int) = if (count == 1) "1 cell" else "$count cells"

/**
 * The names of the word areas of [layout] that sit on something the rules refuse (a crossing panel, the picture, a
 * see-through panel).
 */
private fun underFaults(shape: AspectClass, layout: ShapeLayout): Set<String> =
    wordAreas(layout).filter { underArea(shape.word, it.what, layout, it.area) is UnderProblem }.map { it.what }.toSet()

// The crossings.

private val crossesIt = Regex(": panel (\\d+) crosses it")

/**
 * The word areas of [layout] that a panel crosses, each with the number of the panel the rules name (the topmost one
 * that touches it).
 */
private fun crossings(shape: AspectClass, layout: ShapeLayout): List<Pair<WordArea, Int>> = wordAreas(layout).mapNotNull { word ->
    val sentence = (underArea(shape.word, word.what, layout, word.area) as? UnderProblem)?.sentence ?: return@mapNotNull null
    crossesIt.find(sentence)?.groupValues?.get(1)?.toInt()?.let { word to it }
}

/**
 * [start] with the panels that cross a word area mended where they can be; each panel is tried once, and one that a
 * mend reveals under it is tried in its turn.
 */
private fun mendCrossings(shape: AspectClass, start: ShapeLayout, mends: MutableList<Mend>): ShapeLayout {
    var layout = start
    val tried = mutableListOf<Panel>()
    repeat(2 * MAX_PANELS) {
        val (word, number) = crossings(shape, layout).firstOrNull { (_, n) -> tried.none { it === layout.panels[n - 1] } } ?: return layout
        tried += layout.panels[number - 1]
        mendCrossing(shape, layout, number, word)?.let { layout = it.layout; mends += Mend(shape, MendKind.DECOR_CROSSES_WORDS, it.sentence) }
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
private fun mendCrossing(shape: AspectClass, layout: ShapeLayout, number: Int, word: WordArea): Made? {
    val panel = layout.panels[number - 1]
    if (wordAreas(layout).any { panel.area.holds(it.area) }) return null
    val before = underFaults(shape, layout)
    val settles = { made: Made -> crossings(shape, made.layout).none { (_, n) -> made.layout.panels[n - 1] === made.panel } && before.containsAll(underFaults(shape, made.layout)) }
    return behindHolder(shape, layout, number, word)?.takeIf(settles) ?: trimmed(shape, layout, number, settles)
}

/**
 * Panel [number] listed just before the topmost plain panel that holds [word], with that panel's layer, so that it
 * passes behind it; null when no panel holds the area.
 */
private fun behindHolder(shape: AspectClass, layout: ShapeLayout, number: Int, word: WordArea): Made? {
    val panel = layout.panels[number - 1]
    val holder = layout.panels
        .withIndex()
        .filter { (i, other) -> i != number - 1 && other.isPlain() && other.area.holds(word.area) }
        .maxWithOrNull(compareBy({ it.value.overPicture }, { it.index })) ?: return null
    val rest = layout.panels.filterIndexed { i, _ -> i != number - 1 }
    val at = rest.indexOfFirst { it === holder.value }
    val moved = panel.copy(overPicture = holder.value.overPicture)
    val layer = if (moved.overPicture == panel.overPicture) "" else ", drawn ${if (moved.overPicture) "over" else "behind"} the picture as that panel is,"
    val holding = holder.index + 1
    return Made(
        layout.copy(panels = buildList {
            addAll(rest.take(at))
            add(moved)
            addAll(rest.drop(at))
        }),
        "${shape.word}: panel $number crossed the ${word.what}, which panel $holding already holds; it is now listed just before panel $holding$layer so that it passes behind it.",
        moved
    )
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
        Edge.LEFT -> Area(area.x + cells, area.y, area.w - cells, area.h)
        Edge.RIGHT -> area.copy(w = area.w - cells)
        Edge.TOP -> Area(area.x, area.y + cells, area.w, area.h - cells)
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
    if (shared.isEmpty()) return emptyList()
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
private fun trimmed(shape: AspectClass, layout: ShapeLayout, number: Int, settles: (Made) -> Boolean): Made? {
    val panel = layout.panels[number - 1]
    for (cut in cutsFor(panel.area, wordAreas(layout).map { it.area })) {
        val trim = cut.trim(panel.area)
        val trimOk = trim.w >= 1 && trim.h >= 1 && (bandProblem(shape, number, panel) != null || bandProblem(shape, number, panel.copy(area = trim)) == null)
        val area = if (trimOk) trim else cut.move(panel.area)
        if (!inPanelRange(area)) continue
        val changed = panel.copy(area = area)
        if (wordAreas(layout).any { changed.area.shares(it.area) }) continue
        val candidate = layout.copy(panels = layout.panels.mapIndexed { i, other -> if (i == number - 1) changed else other })
        val how = if (trimOk) "its ${cut.edge.name.lowercase()} edge is moved in by ${cells(cut.cells)}" else "it is moved ${cells(cut.cells)} away from them, because trimming it would leave nothing of it or break its band rule"
        val made = Made(
            candidate,
            "${shape.word}: panel $number crossed the words by ${cells(cut.cells)}; $how.",
            changed
        )
        if (settles(made)) return made
    }
    return null
}

// The cover of the picture.

private val coverFault = Regex("picture: .*cover \\d+ percent of it")

/**
 * True when the rules, run on [layout] as the shape [shape] of [plan], say that the panels over the picture cover more
 * of it than they allow.
 */
private fun coversTooMuch(plan: LayoutPlan, shape: AspectClass, layout: ShapeLayout): Boolean = shapeProblems(
    plan,
    shape,
    layout
).any { coverFault.containsMatchIn(it) }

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
private fun mendCover(
    plan: LayoutPlan,
    shape: AspectClass,
    layout: ShapeLayout,
    mends: MutableList<Mend>
): ShapeLayout {
    val picture = layout.picture ?: return layout
    if (!coversTooMuch(plan, shape, layout)) return layout
    val words = wordAreas(layout)
    val candidates = layout.panels.withIndex().filter { (_, panel) ->
        panel.overPicture && !panel.shape.isMark && !panel.shape.isLine && panel.opacity >= MIN_COVER_OPACITY && words.none { panel.area.shares(it.area) }
    }.sortedByDescending { (_, panel) -> coveredCells(panel, picture.area) }
    var trial = layout
    val moved = mutableListOf<Int>()
    for ((index, _) in candidates) {
        trial = trial.copy(panels = trial.panels.mapIndexed { i, panel -> if (i == index) panel.copy(overPicture = false) else panel })
        moved += index + 1
        if (!coversTooMuch(plan, shape, trial)) {
            mends += moved.map { Mend(shape, MendKind.DECOR_OVER_PICTURE, "${shape.word}: panel $it now lies behind the picture, so the panels over the picture cover no more than half of it.") }
            return trial
        }
    }
    return layout
}

/** How many cells of [picture] the panel covers as the cover rule counts them. */
private fun coveredCells(panel: Panel, picture: Area): Int =
    (0 until GRID).sumOf { y -> (0 until GRID).count { x -> Area(x, y, 1, 1).let { picture.shares(it) && panel.coversCell(it) } } }

// The button.

/** [layout] with its button drawn in the other color when it is drawn in the color it sits on. */
private fun mendButton(shape: AspectClass, layout: ShapeLayout, mends: MutableList<Mend>): ShapeLayout {
    val under = underArea(shape.word, "button area", layout, layout.button.area ?: layout.text.area) as? UnderColor ?: return layout
    val color = layout.button.color
    if (under.role.name != color.name) return layout
    val other = if (color == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
    mends += Mend(shape, MendKind.BUTTON_COLOR, "${shape.word}: the button was ${color.name.lowercase()}, the color it sits on; it is now ${other.name.lowercase()}.")
    return layout.copy(button = layout.button.copy(color = other))
}

// The pictures.

/** What one shape's picture mend made: the plan [accepted] and the [mends]. */
private class PictureMend(
    val accepted: AcceptedPlan,
    val mends: List<Mend>
)

/** The kinds of fault a window that grows can mend. */
private val windowKinds = setOf(Kind.SIZE, Kind.CUT, Kind.MARGIN)

private val panelOfFinding = Regex("^\\w+ panel (\\d+) \\(")

/**
 * [current] with panels over the picture of [shape] put behind it, one at a time, when the picture rules find a panel
 * covering the product or a line crossing it ([findings] are the faults of the shape). A panel is moved only when it
 * shares no cell with a word area; the panels the faults name come first. The change is kept only when the shape then
 * has no such fault and no kind of fault it did not have before. Null when there is no such fault, no panel to move or
 * no set of panels that clears it.
 */
private fun mendLayering(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val faults = findings.filter { it.kind == Kind.COVER || it.kind == Kind.LINE }
    val layout = current.plan.layouts[shape]
    if (faults.isEmpty() || layout == null) return null
    val named = faults.mapNotNull { panelOfFinding.find(it.sentence)?.groupValues?.get(1)?.toInt() }
    val words = wordAreas(layout)
    val candidates = layout.panels.withIndex().filter { (_, panel) ->
        panel.overPicture && !panel.shape.isMark && (panel.shape.isLine || panel.opacity >= MIN_COVER_OPACITY) && words.none { panel.area.shares(it.area) }
    }.sortedBy { (i, _) -> if (i + 1 in named) 0 else 1 }
    val kinds = findings.map { it.kind }.toSet()
    val sizes = job.sizesOf(shape)
    var trial: ShapeLayout = layout
    val moved = mutableListOf<Int>()
    for ((index, _) in candidates) {
        trial = trial.copy(panels = trial.panels.mapIndexed { i, panel -> if (i == index) panel.copy(overPicture = false) else panel })
        moved += index + 1
        val accepted = acceptedOrNull(current.plan.with(shape, trial), current) ?: return null
        val fitted = job.fitted(accepted, sizes)
        val after = job.findings(fitted.template, sizes)
        if (after.none { it.kind == Kind.COVER || it.kind == Kind.LINE } && after.all { it.kind in kinds }) {
            val mends = moved.map { Mend(shape, MendKind.DECOR_OVER_PICTURE, "${shape.word}: panel $it now lies behind the picture, so it no longer covers the product or crosses it with a line.") }
            return PictureMend(fitted, mends)
        }
    }
    return null
}

/**
 * [current] with the button of [shape] drawn in the other color, when the picture rules find it the color of what
 * lies under it (its contrast with that is too low, which can be so for a brand whose two button colors are near to
 * its ground). Kept only when the shape then has no such fault and no kind of fault it did not have before; null
 * otherwise.
 */
private fun mendPictureButton(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val layout = current.plan.layouts[shape]
    if (findings.none { it.kind == Kind.BUTTON } || layout == null) return null
    val color = layout.button.color
    val other = if (color == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
    val accepted = acceptedOrNull(current.plan.with(shape, layout.copy(button = layout.button.copy(color = other))), current) ?: return null
    val sizes = job.sizesOf(shape)
    val fitted = job.fitted(accepted, sizes)
    val kinds = findings.map { it.kind }.toSet()
    val after = job.findings(fitted.template, sizes)
    if (after.any { it.kind == Kind.BUTTON || it.kind !in kinds }) return null
    val sentence = "${shape.word}: the button was ${color.name.lowercase()}, too near the color under it to be seen as a button; it is now ${other.name.lowercase()}."
    return PictureMend(fitted, listOf(Mend(shape, MendKind.BUTTON_COLOR, sentence)))
}

/**
 * The shares of the product's width or height that the window leaves out, below which a side is not named by the
 * picture rule; the same as the rule uses to name the sides of a cut.
 */
private const val CUT_SIDE_SHARE = 0.005

/**
 * The sides of the window of [shape] that a cut or a margin fault names, as the rule's sentence names them: for a cut
 * the sides the product runs out of view on, or the side of the larger share when none is above [CUT_SIDE_SHARE]; for a
 * margin the edge the product comes too near. Every side for the size floor.
 */
private fun namedSides(job: PictureJob, accepted: AcceptedPlan, shape: AspectClass, kinds: Set<Kind>): Set<Side> {
    if (Kind.SIZE in kinds) return Side.entries.toSet()
    val heroes = measurePictureRules(
        accepted.template,
        job.sizesOf(shape),
        job.content,
        job.tokens,
        job.fonts,
        job.pictures
    ).heroes
    return heroes.flatMap { m ->
        when {
            Kind.CUT in kinds && m.cut > PICTURE_MAX_CUT -> {
                val named = listOf(
                    Side.LEFT to m.cutLeft,
                    Side.RIGHT to m.cutRight,
                    Side.TOP to m.cutTop,
                    Side.BOTTOM to m.cutBottom
                ).filter { it.second > CUT_SIDE_SHARE }.map { it.first }
                named.ifEmpty {
                    if (m.cutHigh >= m.cutWide) listOf(if (m.cutTop > m.cutBottom) Side.TOP else Side.BOTTOM) else listOf(if (m.cutLeft > m.cutRight) Side.LEFT else Side.RIGHT)
                }
            }
            Kind.MARGIN in kinds && m.cut <= PICTURE_MAX_CUT && (m.margin ?: 1.0) < PICTURE_MIN_MARGIN -> listOfNotNull(m.marginSide?.let { Side.valueOf(it.uppercase()) })
            else -> emptyList()
        }
    }.toSet()
}

/** The phrase that says what a growth of the window mended, for each kind of fault it was asked to. */
private fun mended(kind: Kind): String = when (kind) {
    Kind.SIZE -> "is drawn at the size floor"
    Kind.CUT -> "is no longer cut off"
    else -> "keeps clear of the window's edge"
}

/**
 * [current] with the window of [shape] grown when the product is drawn under the size floor, cut off or too near an
 * edge there: on the sides the fault names, one cell at a time, to the first size at which none of those faults is left
 * and no other kind of fault has come in. Null when the shape has none of them, when no side has room, and when no size
 * within the room does it.
 */
private fun mendWindow(job: PictureJob, current: AcceptedPlan, shape: AspectClass): PictureMend? {
    val sizes = job.sizesOf(shape)
    val before = job.findings(current.template, sizes)
    val kinds = before.map { it.kind }.toSet()
    val targeted = kinds.filter { it in windowKinds }.toSet()
    val layout = current.plan.layouts[shape]
    val picture = layout?.picture
    if (targeted.isEmpty() || picture == null) return null
    val sides = namedSides(job, current, shape, targeted).takeIf { it.isNotEmpty() } ?: return null
    val growth = enlargedWindow(job, current, shape, sides) { after -> after.none { it.kind in windowKinds } && after.all { it.kind in kinds } } ?: return null
    val accepted = acceptedOrNull(current.plan.withPictures(mapOf(shape to picture.copy(area = growth.after))), current) ?: return null
    val kind = when {
        Kind.SIZE in targeted -> MendKind.WINDOW_SIZE
        Kind.CUT in targeted -> MendKind.WINDOW_CUT
        else -> MendKind.WINDOW_MARGIN
    }
    val sentence = "${shape.word}: the picture window grew from ${growth.before.w} by ${growth.before.h} cells to ${growth.after.w} by ${growth.after.h}, so the product " +
        targeted.sortedBy { it.ordinal }.joinToString(" and ") { mended(it) } + "."
    return PictureMend(job.fitted(accepted, sizes), listOf(Mend(shape, kind, sentence)))
}
