package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.mend.ladder.holdsAtEverySize
import io.github.clacy44.creative.pipeline.template.plan.mend.ladder.mendDevices
import io.github.clacy44.creative.pipeline.template.plan.mend.ladder.shapesWithDevices
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts

/**
 * The plan [accepted] with the faults of its pictures that are near misses corrected, or null when there is none or the
 * corrected plan does not pass the written rules and compile. Takes what [enlargeToSizeFloor] takes, so that the loop
 * may call one in place of the other. The devices of each shape go first, once, through the device ladder
 * (plan/mend/ladder): a rider the layout draws nothing of is taken out of the plan, a disc that does not stand on the
 * seam returns to the text column, and a rider, the seam's wedge or a panel that spoils the ground under the words,
 * covers the product or crosses it is slid, shortened, faded or taken out, step by step, the first step that mends it
 * without a new kind of fault being kept; the plan is then measured once at every size and nothing is returned if a
 * kind of fault has come in anywhere. Two kinds of fault are mended after that, shape by shape: a panel over the picture that
 * covers the product or whose line crosses it is put behind the picture, one panel at a time (a panel that holds words,
 * or shares a cell with them, is never moved), and the shape is kept only when the fault is gone; a window that draws
 * the product under the size floor, cuts it or leaves it too near an edge grows into the room the plan leaves free, on
 * the sides the fault names (every free side for the size floor), and the shape is kept only when the fault is gone and
 * no other kind has come in. A button whose color is the color under it is drawn in the other color, and the shape
 * is kept only when the fault is gone. A shape that cannot be mended is left as it was. The plan is then fitted again, and
 * each window that the fit lays anew is told with the mend the fit itself tells for it (the window of a product it cuts),
 * after the mends before it. The caller runs every check again on the plan returned.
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
    var laddered = false
    val mends = mutableListOf<Mend>()
    val shapes = (findings.map { it.shape } + shapesWithDevices(accepted.plan)).distinct().sortedBy { planShapes.indexOf(it) }

    for (shape in shapes) {
        var mine = findings.filter { it.shape == shape }

        mendDevices(job = job, current = current, shape = shape, findings = mine)?.let { made ->
            current = made.accepted
            mends += made.mends
            laddered = true
            mine = job.findings(current.template, job.sizesOf(current.template, shape))
        }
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

    if (mends.isEmpty())
        return null

    // The plan is fitted again after the mends, and a window that the fit lays anew is told as the fit tells it: once, after the mends
    // that came before it, and not again where an earlier mend of this call told the same window.
    val refitted = job.refit(current)
    val fitted = refitted.accepted
    val told = mends + refitted.mends.filter { laid -> mends.none { it.shape == laid.shape && it.sentence == laid.sentence } }

    return if (laddered && !holdsAtEverySize(job, findings, fitted)) null else MendedPlan(fitted, told)
}
