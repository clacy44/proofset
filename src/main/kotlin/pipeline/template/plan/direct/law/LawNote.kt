package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim

/**
 * What a law left out or changed when it expanded a direction, and why, as one plain sentence. [shape] is the class of
 * size the sentence is about, or null when it is about the whole plan. [claim] is what the sentence says of a device, when it says one.
 */
data class LawNote(
    val shape: AspectClass?,
    val sentence: String,
    val claim: DeviceClaim? = null
)
