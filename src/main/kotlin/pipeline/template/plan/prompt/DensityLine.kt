package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density

/** What a candidate is told of the density it is asked for, in one line after its motif: how many devices, where, and the texture. */
internal fun densitySentence(density: Density): String = when (density) {
    Density.QUIET -> "density: quiet: one or two devices in each of square, portrait and landscape, a calm ground around the words, no texture marks."
    Density.BALANCED -> "density: balanced: two to four devices in each of square, portrait and landscape, at least one crossing the picture's edge."
    Density.RICH -> "density: rich: four to six devices in each of square, portrait and landscape, at least two crossing the picture's edge and one lying over another, a texture mark, and devices in the wide and strip banners (\"banners\")."
}
