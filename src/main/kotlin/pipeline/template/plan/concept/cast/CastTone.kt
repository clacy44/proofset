package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.directionFits
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * [cells] with exactly one of them given a toned backdrop, for a campaign whose pictures are cut-outs ([kind] is [PictureKind.PRODUCT]) and a
 * request of two or more candidates: a tone is for the backdrop under a cut-out product, which stays in its colors on top (a located scene and a
 * pack shot are never toned, and a request of one candidate is left as it is). It goes to the last candidate whose style and density ([densityOf])
 * allow one, deep when the style allows it and its ground is light, else mono; no cell is stamped when one already has a tinted ground or a tinted
 * full photograph, or when no style allows a tone (organic and photoLed take none). The tone is no axis of variety.
 */
fun withBackdropTone(
    cells: List<CandidateCell>,
    kind: PictureKind?,
    densityOf: (Style) -> Density?,
    lightRoles: Set<Role>
): List<CandidateCell> {
    if (kind != PictureKind.PRODUCT || cells.size < 2)
        return cells

    if (cells.any { it.cell.ground == GroundClass.TINTED || it.cell.skeleton == Skeleton.FULL_TINTED })
        return cells

    for (index in cells.indices.reversed()) {
        val candidate = cells[index]
        val order = if (candidate.cell.ground == GroundClass.LIGHT) listOf(PictureTone.DEEP, PictureTone.MONO) else listOf(PictureTone.MONO, PictureTone.DEEP)
        val tone = order.firstOrNull { toned ->
            directionFits(ArtDirection(photo = PhotoDirection(tone = toned)), candidate.style, densityOf(candidate.style), lightRoles, setOf("photo.tone"))
        } ?: continue

        return cells.mapIndexed { i, each -> if (i == index) each.copy(cell = each.cell.copy(tone = tone)) else each }
    }

    return cells
}
