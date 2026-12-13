package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.variety.varietyProblems
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.faultsOf
import io.github.clacy44.creative.studio.design.picture.DesignLook
import kotlinx.coroutines.CancellationException

/** The picture judgment of a plan after the fill, and the shapes the fill changed, told as [mends]. */
internal data class FilledJudgment(
    val judgment: PictureJudgment,
    val mends: List<Mend>
)

/**
 * [accepted] filled (PlanFill.kt) and judged by the picture rules again, with the shapes the fill changed told as
 * mends; null when the fill changes nothing, when the concept, the direction or the system finds a fault in the
 * filled plan that it did not find in [accepted], when the picture rules find a kind of fault in a shape that they
 * did not find in [accepted], or when the work stops. The plan then stays as the model wrote it. A plan that carries a
 * direction is filled by the fit of the words (LawWords.kt), with the limit copy measured as well, and not on the second
 * judging after the picture mend ([mendPicturesAllowed] false), so that it never rewrites a class that mend changed.
 * When the guard turns the whole fill away (the classes' cells and the story's fields together) the story's law is tried alone
 * ([Corrections.lawStory]) under the same guard, and the plan as it was is judged once for both tries. When the guard turns every try away,
 * [onRefused] is told the first reason in plain words ([fillRefusalReason]) once; a fill that is kept, or a fill that changes nothing, tells none.
 */
internal fun filledJudgment(
    design: LayoutDesign,
    plan: DesignPlan,
    accepted: AcceptedPlan,
    look: DesignLook,
    concept: PlanConcept?,
    conceptFaults: List<Fault>,
    mendPicturesAllowed: Boolean,
    onRefused: (String) -> Unit = {}
): FilledJudgment? = try {
    val proofOf = plan.context.proof
    val directed = accepted.plan.direction != null
    val formats = design.formatsOf(plan)
    val meter = lawWordsMeter(formats, proofOf.copy, proofOf.tokens, proofOf.fonts, look.labeled)

    val filled = when {
        directed && !mendPicturesAllowed -> null
        directed -> {
            val words = design.corrections.lawWords(accepted, meter)
            val cleared = design.corrections.fullClear(
                words.accepted,
                formats,
                plan.context.marketContent,
                proofOf.tokens,
                proofOf.fonts,
                look.labeled
            )

            // A clearing that gave the tall class another window gave the story another photograph: the story's law reads the plan as it is drawn, and decides the story again.
            words.thenCleared(cleared).thenStoried(design.corrections.lawStory, meter, words.accepted.plan.layouts.tall)
        }
        else -> design.corrections.fill(accepted, campaignMeter(formats, proofOf.copy, proofOf.tokens, proofOf.fonts, look.labeled))
    }

    if (filled == null)
        return null

    val kept = conceptFaults.map { it.sentence }.toSet()

    val content = plan.context.marketContent
    val findingsOf = { template: Template ->
        pictureFindings(
            template = template,
            formats = formats,
            content = content,
            tokens = proofOf.tokens,
            fonts = proofOf.fonts,
            pictures = look.labeled
        ).map { it.shape to it.kind }.toSet()
    }

    // What the plan as it was is judged to have, read once, and only when a fill asks: the story-alone retry judges the same plan as it was, and the two
    // judgings share these. The filled plan is judged by the picture rules before its lines are counted, so the plan as it was is judged the same way:
    // a rider that the judging drops or moves is not the fill's.
    val judgedAsItWas by lazy { judgePictures(design, plan, accepted, look).accepted.template }
    val findingsBefore by lazy { findingsOf(judgedAsItWas) }
    val leftOutBefore by lazy { leftOutOf(judgedAsItWas, formats, plan) }
    var refusal: String? = null

    // One fill judged: the concept is no worse, the picture rules find no new kind of fault and no size leaves out a line it kept (FillGuard.kt). The guard is the
    // same whatever is filled.
    fun judgedFill(filled: FilledPlan): FilledJudgment? {
        val filledPlan = filled.accepted.plan
        val conceptAgain = buildList {
            addAll(
                concept?.let {
                    val problems = conceptProblems(filledPlan, it) + directionProblems(filledPlan, it)

                    faultsOf(problems + systemProblems(filledPlan, it) + varietyProblems(filledPlan, it))
                }.orEmpty()
            )
        }

        return if (filled.mends.isEmpty() || conceptAgain.any { it.sentence !in kept }) {
            null
        } else {
            val fitted = judgePictures(design, plan, filled.accepted, look)

            // The picture stage's fit may give the tall class another focus and zoom after the story's law has read the plan: a story that draws the tall pair (it has no crop of its own) is then drawn with a
            // pair the law never judged, so the law decides the story again on the plan as it is drawn, and the plan is judged once more.
            val relaid = if (directed && fitted.accepted.plan.layouts.tall.picture != filled.accepted.plan.layouts.tall.picture) {
                FilledPlan(fitted.accepted, filled.shapes, filled.mends, filled.refusals)
                    .thenStoried(design.corrections.lawStory, meter, filled.accepted.plan.layouts.tall)
                    .takeIf { it.accepted.plan != fitted.accepted.plan }
            } else {
                null
            }

            val judged = if (relaid == null) fitted else judgePictures(design, plan, relaid.accepted, look)
            val faultsAfter = findingsOf(judged.accepted.template)
            val leftOutAfter = leftOutOf(judged.accepted.template, formats, plan)

            // A size that has to leave out a line, or squeeze one, that it kept before the fill is a worse plan, whatever the
            // picture rules say (FillGuard.kt).
            val noWorse = fillIsNoWorse(
                directed = directed,
                before = { findingsBefore },
                after = faultsAfter,
                leftOutBefore = { leftOutBefore },
                leftOutAfter = leftOutAfter
            )

            if (!noWorse && refusal == null) {
                val shapesMore = (faultsAfter - findingsBefore).map { it.first }.toSet()

                refusal = fillRefusalReason(leftOutAfter - leftOutBefore, shapesMore, formats)
            }

            if (noWorse) FilledJudgment(judged, relaid?.mends ?: filled.mends) else null
        }
    }

    // A fill the guard turns away carries the classes' cells and the story's three fields together: the story is then tried alone, under the same guard, so that its
    // choice stands or falls on its own and is not lost with cells it never depended on (the story's law owns its fields; story-kept.md).
    val judgment = judgedFill(filled) ?: if (directed) judgedFill(design.corrections.lawStory(accepted, meter)) else null

    if (judgment == null)
        refusal?.let(onRefused)

    judgment
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
