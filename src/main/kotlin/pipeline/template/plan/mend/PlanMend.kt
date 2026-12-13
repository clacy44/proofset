package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH

// The studio's corrections of near misses. A correction is made only when the plan would otherwise be refused for that
// fault; it trims or moves a decoration by at most two cells, puts panels behind the picture, changes a button color,
// cuts a name at a word or grows a picture window by up to twelve cells, adds no panel and removes none, and the
// corrected plan is judged by every check again. A panel that holds words is never touched, and a fault that needs more
// than a small move (a crossing three cells deep, a panel that cannot keep off the words) is left to the model.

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

    if (mends.isEmpty())
        return CorrectedPlan(plan = plan, mends = emptyList())

    val layouts = shapes.fold(named.layouts) { layouts, (shape, made) -> layouts.with(shape, made.layout) }

    return CorrectedPlan(named.copy(layouts = layouts), mends)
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
                sentence = "The name had ${plan.name.length} characters; it is cut at a word to \"$it\", which has ${it.length}."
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
    if (text.length <= max)
        return text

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
    val crossed = mendCrossings(shape, start, plan.angle, mends)
    val covered = mendCover(plan = plan, shape = shape, layout = crossed, mends = mends)
    val colored = mendButton(shape, covered, mends)

    return ShapeMend(colored, mends)
}
