package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH

// The studio's corrections of near misses. A correction is made only when the plan would otherwise be refused for that
// fault; it trims or moves a decoration by at most two cells, puts panels behind the picture, changes a button color,
// cuts a name at a word or grows a picture window by up to twelve cells, adds no panel and removes none, and the
// corrected plan is judged by every check again. A panel that holds words is never touched, and a fault that needs more
// than a small move (a crossing three cells deep, a panel that cannot keep off the words) is left to the model.

/** What kind of fault a correction mended. */
enum class MendKind {
    NAME,
    BUTTON_COLOR,
    DECOR_CROSSES_WORDS,
    DECOR_OVER_PICTURE,
    WINDOW_SIZE,
    WINDOW_CUT,
    WINDOW_MARGIN,
    FILL
}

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
fun mendPlan(plan: LayoutPlan): CorrectedPlan {
    val (named, nameMends) = mendNames(plan)
    val shapes = planShapes.map { shape -> shape to mendShape(named, shape) }
    val mends = nameMends + shapes.flatMap { (_, made) -> made.mends }
    if (mends.isEmpty()) return CorrectedPlan(plan = plan, mends = emptyList())

    val layouts = shapes.fold(named.layouts) { layouts, (shape, made) -> layouts.with(shape, made.layout) }

    return CorrectedPlan(named.copy(layouts = layouts), mends)
}

/**
 * The plan [accepted] with the faults of its pictures that are near misses corrected, or null when there is none or the
 * corrected plan does not pass the written rules and compile. Takes what [enlargeToSizeFloor] takes, so that the loop
 * may call one in place of the other. Two kinds of fault are mended, shape by shape: a panel over the picture that
 * covers the product or whose line crosses it is put behind the picture, one panel at a time (a panel that holds words,
 * or shares a cell with them, is never moved), and the shape is kept only when the fault is gone; a window that draws
 * the product under the size floor, cuts it or leaves it too near an edge grows into the room the plan leaves free, on
 * the sides the fault names (every free side for the size floor), and the shape is kept only when the fault is gone and
 * no other kind has come in. A button whose color is the color under it is drawn in the other color, and the shape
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

        mendLayering(job = job, current = current, shape = shape, findings = mine)?.let { made ->
            current = made.accepted
            mends += made.mends
        }
        mendPictureButton(job = job, current = current, shape = shape, findings = mine)?.let { made ->
            current = made.accepted
            mends += made.mends
        }
        mendWindow(job, current, shape)?.let { made ->
            current = made.accepted
            mends += made.mends
        }
    }

    return if (mends.isEmpty()) null else MendedPlan(job.fitted(current), mends)
}

// The names.

/** [plan] with a name or idea that is too long cut at a word, and the corrections. */
private fun mendNames(plan: LayoutPlan): CorrectedPlan {
    val name = plan.name.takeIf { it.length > MAX_NAME_LENGTH }?.let { cutAtWord(it, MAX_NAME_LENGTH) }
    val idea = plan.idea.takeIf { it.length > MAX_IDEA_LENGTH }?.let { cutAtWord(it, MAX_IDEA_LENGTH) }
    val mends = listOfNotNull(
        name?.let {
            Mend(
                shape = null,
                kind = MendKind.NAME,
                sentence = "The name had ${plan.name.length} characters; it is cut at a word to \"$it\", " +
                    "which has ${it.length}."
            )
        },
        idea?.let {
            Mend(
                shape = null,
                kind = MendKind.NAME,
                sentence = "The idea had ${plan.idea.length} characters; it is cut at a word to ${it.length}."
            )
        }
    )

    return CorrectedPlan(plan.copy(name = name ?: plan.name, idea = idea ?: plan.idea), mends)
}

/**
 * [text] cut to at most [max] characters at the end of a word: at the last space within [max] characters, with the
 * spaces and signs that join words (and the commas) taken off the end. A text whose first [max] characters hold no
 * space is cut at [max].
 */
internal fun cutAtWord(text: String, max: Int): String {
    if (text.length <= max) return text

    val space = text.substring(0, max + 1).lastIndexOf(' ')
    val end = if (space > 0) space else max
    val cut = text.substring(0, end)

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
    val covered = mendCover(plan = plan, shape = shape, layout = crossed, mends = mends)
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

internal fun LayoutPlan.with(shape: AspectClass, layout: ShapeLayout): LayoutPlan =
    copy(layouts = layouts.with(shape, layout))
