package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density

/** The motifs a quiet design takes first: the ones that leave a calm ground. Print is a texture mark, not one of them. */
private val quietHeads = listOf(PlanMotif.QUIET, PlanMotif.FRAMES)

/** The motifs a rich design takes first: the texture motifs and the bands. */
private val richHeads = textureMotifs.toList() + PlanMotif.BANDS

/**
 * [this], a family's motif preference, moved to suit [density]: quiet puts quiet
 * and frames first (print is a texture mark, and a quiet design has none); rich puts the texture motifs and the bands
 * first and never gives quiet (kept only where it is all there is); balanced and no density leave the list as it is.
 * The rest of the list keeps its order.
 */
internal fun List<PlanMotif>.forDensity(density: Density?): List<PlanMotif> = when (density) {
    Density.QUIET -> headed(quietHeads)
    Density.RICH -> headed(richHeads).filter { it != PlanMotif.QUIET }.ifEmpty { this }
    Density.BALANCED, null -> this
}

private fun List<PlanMotif>.headed(heads: List<PlanMotif>): List<PlanMotif> = heads.filter { it in this } + filter { it !in heads }
