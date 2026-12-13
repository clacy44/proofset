package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim

/**
 * One step of the ladder: the [layout] a shape has when the step is taken, the [kind] of mend it is and the [sentence]
 * that tells a person what was changed and why. A step is only a proposal; the ladder keeps it when the class, rebuilt
 * and measured again, has its fault mended and no new kind of fault. [claim] is what the sentence says of a device, when it says one.
 */
internal class Rung(
    val kind: MendKind,
    val layout: ShapeLayout,
    val sentence: String,
    val claim: DeviceClaim? = null
)
