package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionAnswerRepairText
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionRepairText
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.studio.design.look.SentWords
import io.github.clacy44.creative.studio.design.look.shownFaults
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.renderedLine
import io.github.clacy44.creative.studio.keys.redactSecrets
import kotlin.time.TimeSource

/**
 * The request that follows a refusal of an answer that was asked for as an art direction: always a whole rewritten
 * direction. For an answer that was no direction, the answer as it was and the reasons. For a direction that was read, the
 * previous direction, what the studio changed or left out of it when it expanded it, the faults by class of size with the
 * keys of the direction that decide each class, and the drawings of the plan the studio expanded, corrected and fitted in
 * the sizes of the shapes the faults name ([drawingsOf]), which go before the campaign's photographs.
 */
internal suspend fun LayoutRepair.directionRequest(
    plan: DesignPlan,
    first: String,
    reply: LayoutReply,
    result: Judged,
    look: DesignLook,
    sent: SentWords
): RepairRequest {
    val answered = result.answered
        ?: return RepairRequest(directionAnswerRepairText(first, calls.answerOf(reply), result.problems), look.prompt)

    val secrets = secretSource.secretValues()
    val faultsShown = shownFaults(result.faults)
    val started = TimeSource.Monotonic.markNow()
    val drawings = drawingsOf(plan, result.drawable, look, sent, faultsShown.mapNotNull { it.shape })
    val renderMs = started.elapsedNow().inWholeMilliseconds.takeIf { drawings.isNotEmpty() }
    val text = directionRepairText(
        first = first,
        previous = redactSecrets(encodeDirected(answered).take(MAX_PLAN_TEXT), secrets),
        mends = result.mends.map { it.copy(sentence = redactSecrets(it.sentence, secrets)) },
        faults = faultsShown.map { ProofFault(it.shape, redactSecrets(it.sentence, secrets)) },
        rendered = drawings.map(::renderedLine)
    )

    return RepairRequest(text, drawings.map { it.picture } + look.prompt, renderMs)
}
