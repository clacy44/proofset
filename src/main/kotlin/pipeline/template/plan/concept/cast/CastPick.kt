package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell

/**
 * The system of one candidate of a cast: its [cell], whether the model chose it ([byModel]) or the studio did, the
 * model's [reason], and the studio's [note], the sentence that says why the studio chose this place itself (null for a
 * place the model chose).
 */
class CastPick(
    val cell: CandidateCell,
    val byModel: Boolean,
    val reason: String? = null,
    val note: String? = null
)
