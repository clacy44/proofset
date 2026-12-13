package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import kotlinx.serialization.Serializable

/**
 * The system the model casts one candidate in: a [style] and a value on each of the five axes of a cell, with the
 * [reason] it gives in one sentence. [end] and [upright] together are the photograph position. [riders] is the list of
 * the families of the devices that ride the edge of a split; for any other skeleton the studio leaves it unread. Every
 * key is required and none may be null.
 */
@Serializable
data class CastCell(
    val style: Style,
    val skeleton: Skeleton,
    val riders: List<RiderFamily>,
    val ground: GroundClass,
    val end: LineEnd,
    val upright: UprightSide,
    val contrast: TypeContrast,
    val reason: String
)
