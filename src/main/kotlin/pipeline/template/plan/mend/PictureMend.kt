package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word

// The pictures.

/** What one shape's picture mend made: the plan [accepted] and the [mends]. */
internal class PictureMend(
    val accepted: AcceptedPlan,
    val mends: List<Mend>
)

private val panelOfFinding = Regex("^\\w+ panel (\\d+) \\(")

/**
 * [current] with panels over the picture of [shape] put behind it, one at a time, when the picture rules find a panel
 * covering the product or a line crossing it ([findings] are the faults of the shape). A panel is moved only when it
 * shares no cell with a word area; the panels the faults name come first. The change is kept only when the shape then
 * has no such fault and no kind of fault it did not have before. Null when there is no such fault, no panel to move or
 * no set of panels that clears it.
 */
internal fun mendLayering(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val faults = findings.filter { it.kind == Kind.COVER || it.kind == Kind.LINE }
    val layout = current.plan.layouts[shape]

    if (faults.isEmpty() || layout == null)
        return null

    val named = faults.mapNotNull { fault ->
        val match = panelOfFinding.find(fault.sentence)
        val number = match?.groupValues?.get(1)
        number?.toInt()
    }
    val words = wordAreas(layout)
    val candidates = layout.panels
        .withIndex()
        .filter { (_, panel) ->
            val overPicture = panel.overPicture && !panel.shape.isMark
            val covers = panel.shape.isLine || panel.opacity >= MIN_COVER_OPACITY
            overPicture && covers && words.none { panel.area.shares(it.area) }
        }
        .sortedBy { (i, _) -> if (i + 1 in named) 0 else 1 }
    val kinds = findings.map { it.kind }.toSet()
    val sizes = job.sizesOf(current.template, shape)

    var trial: ShapeLayout = layout
    val moved = mutableListOf<Int>()

    for ((index, _) in candidates) {
        val behind = trial.panels.mapIndexed { i, panel -> if (i == index) panel.copy(overPicture = false) else panel }
        trial = trial.copy(panels = behind)
        moved += index + 1

        val accepted = acceptedOrNull(current.plan.with(shape, trial), current) ?: return null
        val fitted = job.fitted(accepted, sizes)
        val after = job.findings(fitted.template, sizes)
        val coverGone = after.none { it.kind == Kind.COVER || it.kind == Kind.LINE }

        if (coverGone && after.all { it.kind in kinds }) {
            val mends = moved.map {
                Mend(shape, MendKind.DECOR_OVER_PICTURE, "${shape.word}: panel $it now lies behind the picture, so it no longer covers the product or crosses it with a line.")
            }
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
internal fun mendPictureButton(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val layout = current.plan.layouts[shape]

    if (findings.none { it.kind == Kind.BUTTON } || layout == null)
        return null

    val color = layout.button.color
    val other = if (color == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
    val recolored = layout.copy(button = layout.button.copy(color = other))
    val accepted = acceptedOrNull(current.plan.with(shape, recolored), current) ?: return null

    val sizes = job.sizesOf(current.template, shape)
    val fitted = job.fitted(accepted, sizes)
    val kinds = findings.map { it.kind }.toSet()
    val after = job.findings(fitted.template, sizes)

    if (after.any { it.kind == Kind.BUTTON || it.kind !in kinds })
        return null

    val sentence = "${shape.word}: the button was ${color.name.lowercase()}, too near the color under it to be seen as a button; it is now ${other.name.lowercase()}."

    return PictureMend(fitted, listOf(Mend(shape, MendKind.BUTTON_COLOR, sentence)))
}
