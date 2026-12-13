package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend

/**
 * The plan after the clearing of one class's full photograph ([FullClearing]), and the [mend] that tells what was done. [replacesLayout] is true where the class was laid anew (the photograph set in a
 * window beside the words), so that what the words' fit told of the layout it laid is no longer true; it is false where the layout the words' fit chose is kept and only the photograph's zoom, focus or anchor
 * changed (the placement and the crop), so that the sentences of the words' fit still describe what is drawn.
 */
internal class ClearedShape(
    val accepted: AcceptedPlan,
    val mend: Mend,
    val replacesLayout: Boolean = true
)
