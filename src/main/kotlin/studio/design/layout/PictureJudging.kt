package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.design.picture.DesignLook
import kotlinx.coroutines.CancellationException

/**
 * [Corrections.pictures] for [accepted], with the sizes and copy of the job: null when nothing is corrected or the
 * work stops.
 */
internal fun mendedPictures(design: LayoutDesign, plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): MendedPlan? = try {
    val proofOf = plan.context.proof
    design.corrections.pictures(
        accepted,
        design.formatsOf(plan),
        plan.context.marketContent,
        proofOf.tokens,
        proofOf.fonts,
        look.labeled
    )
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/**
 * What the picture stage comes to for [accepted]: zoom and focus of a pack shot's window are arithmetic, so the
 * studio sets them first (Corrections.fit), and the picture rules judge the plan as fitted. The picture rules need the
 * photograph, which a stored layout does not know, so only the designer runs them (never the gate or the proof).
 */
internal fun judgePictures(design: LayoutDesign, plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment {
    val formats = design.formatsOf(plan)
    val proofOf = plan.context.proof
    val fit = design.corrections.fit(
        accepted,
        formats,
        plan.context.marketContent,
        proofOf.tokens,
        proofOf.fonts,
        look.labeled
    )
    val problems = pictureProblems(
        template = fit.accepted.template,
        formats = formats,
        content = plan.context.marketContent,
        tokens = proofOf.tokens,
        fonts = proofOf.fonts,
        pictures = look.labeled
    )

    return PictureJudgment(fit.accepted, fit.shapes.map { it.word }, problems, fit.mends)
}

/**
 * [judgePictures] for a plan that is refused at an earlier stage, which it must not turn into a failure: null when
 * the extra judging stops.
 */
internal fun judgedPictures(design: LayoutDesign, plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment? = try {
    judgePictures(design, plan, accepted, look)
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
