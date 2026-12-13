package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.SEAM_LEANS
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * The steps, in the order the ladder takes them, that mend the wedge of the seam of [layout] (the seam itself) of the
 * shape [shape] for [fault]: turn the end where the cut reaches furthest to the other end (a diagonal seam only), make
 * the seam flatter one step at a time (a diagonal seam leans 6 degrees less, an arc is one step shallower), and last
 * make the seam straight, so that no wedge is drawn and the window's edge stays. A thin strip that shows beside the
 * wedge is mended by the straight seam alone. No step when the shape has no seam or its seam is straight already.
 */
internal fun wedgeRungs(shape: AspectClass, layout: ShapeLayout, fault: LadderFault): List<Rung> {
    val seam = layout.seam

    if (seam == null || seam.shape == SeamShape.STRAIGHT)
        return emptyList()

    val straight = Rung(
        MendKind.SEAM_STRAIGHT,
        layout.copy(seam = Seam(SeamShape.STRAIGHT)),
        "${shape.word}: the seam was made straight, so that the picture's edge stands as it is and the wedge ${fault.effect()}."
    )

    if (fault == LadderFault.LEFTOVER)
        return listOf(straight)

    return flips(shape, layout, seam, fault) + flatter(shape, layout, seam, fault) + straight
}

private fun flips(shape: AspectClass, layout: ShapeLayout, seam: Seam, fault: LadderFault): List<Rung> {
    if (seam.shape != SeamShape.DIAGONAL)
        return emptyList()

    val other = if (seam.rise == SeamRise.START) SeamRise.END else SeamRise.START
    val sentence = "${shape.word}: the seam's cut was turned to reach furthest at the other end of the picture's edge, so that the wedge ${fault.effect()}."

    return listOf(Rung(MendKind.SEAM_FLIPPED, layout.copy(seam = seam.copy(rise = other)), sentence))
}

private fun flatter(shape: AspectClass, layout: ShapeLayout, seam: Seam, fault: LadderFault): List<Rung> {
    if (seam.shape == SeamShape.DIAGONAL)
        return SEAM_LEANS
            .filter { it < seam.lean }
            .sortedDescending()
            .map { lean ->
                val sentence = "${shape.word}: the seam's lean was lowered from ${seam.lean} to $lean degrees, so that the wedge ${fault.effect()}."

                Rung(MendKind.SEAM_FLATTER, layout.copy(seam = seam.copy(lean = lean)), sentence)
            }

    return SeamDepth.entries
        .filter { it < seam.depth }
        .sortedDescending()
        .map { depth ->
            val sentence = "${shape.word}: the seam's curve was made shallower, from ${seam.depth.name.lowercase()} to ${depth.name.lowercase()}, so that the wedge ${fault.effect()}."

            Rung(MendKind.SEAM_FLATTER, layout.copy(seam = seam.copy(depth = depth)), sentence)
        }
}
