package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim

/**
 * One correction: the [shape] it was made in (null for the name), what [kind] of fault it mended and a [sentence] that
 * says what was changed. [claim] is what the sentence says of a device, when it says one, so that it can be held against what is drawn.
 */
data class Mend(
    val shape: AspectClass?,
    val kind: MendKind,
    val sentence: String,
    val claim: DeviceClaim? = null
)
