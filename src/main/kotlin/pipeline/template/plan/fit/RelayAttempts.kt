package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Placement
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Resolved
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fullWindowLayout
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawLayoutAt
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawWindowCells
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.fill.counted
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.abs

/** A layout the step tries for a class, and the sentence that tells it when it is the one taken. */
internal class Attempt(
    val layout: ShapeLayout,
    val sentence: String
)


/** The layouts [relaidPackWindow] tries for [shape], in the order it tries them. */
internal fun relaidAttempts(shape: AspectClass, resolved: Resolved, layout: ShapeLayout, noun: String): Sequence<Attempt> {
    val area = checkNotNull(layout.picture).area
    val axis = resolved.placementIn(shape).axis
    val own = if (axis == Axis.UPRIGHT) area.h else area.w
    val unit = if (axis == Axis.UPRIGHT) "row" else "column"
    val ownCounts = lawWindowCells(shape, resolved)
    val columnCounts = lawWindowCells(shape, resolved.withButtonInColumn()).filter { it !in ownCounts }
    val nearest = compareBy<Int>({ abs(it - own) }, { -it })

    val withOwnButton = ownCounts.filter { it != own }.sortedWith(nearest).asSequence().map {
        Attempt(laidAt(shape, resolved, it), "${windowSentence(shape, it, unit, noun)}.")
    }
    val withColumnButton = columnCounts.sortedWith(nearest).asSequence().map {
        val sentence = "${windowSentence(shape, it, unit, noun)}, and the button joins the words' column: a row of its own left the words too few."

        Attempt(laidAt(shape, resolved.withButtonInColumn(), it), sentence)
    }

    val whole = resolved.direction.arrangement == Arrangement.FULL && !resolved.packShot
    val insets = if (whole) emptySequence() else insetAttempts(shape, layout, axis, noun)
    val other = if (shape == AspectClass.SQUARE) squareOtherAxisAttempts(resolved, axis, noun) else emptySequence()

    return withOwnButton + withColumnButton + insets + other
}


/**
 * The layout of [shape] under [resolved] with the photograph taking [cells] cells: the laws' own, except for a full photograph that is
 * not a pack shot's, which is set in a window beside the words with its tone kept ([fullWindowLayout]), as the clearing sets it, at the
 * [placed] end where one is given.
 */
internal fun laidAt(shape: AspectClass, resolved: Resolved, cells: Int, placed: Placement? = null): ShapeLayout =
    if (resolved.direction.arrangement == Arrangement.FULL && !resolved.packShot)
        fullWindowLayout(shape, resolved, mutableListOf(), cells, placed)
    else
        lawLayoutAt(shape, resolved, cells)

internal fun windowSentence(shape: AspectClass, cells: Int, unit: String, noun: String): String =
    "The ${shape.word} lays the photograph's window ${counted(cells, unit)} ${if (unit == "row") "deep" else "wide"} so that the whole $noun shows"


/** [this] with the button of its direction in the words' column. */
internal fun Resolved.withButtonInColumn(): Resolved =
    Resolved(direction.copy(button = direction.button.copy(place = ButtonPlace.COLUMN)), placements, packShot)
