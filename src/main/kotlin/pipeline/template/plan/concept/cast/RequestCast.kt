package io.github.clacy44.creative.pipeline.template.plan.concept.cast

/** The cast of a request after the check: the [picks], one for each candidate in order, and the [notes] that say where the studio chose. */
class RequestCast(
    val picks: List<CastPick>,
    val notes: List<String>
)
