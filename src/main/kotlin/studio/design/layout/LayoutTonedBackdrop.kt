package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.withBackdropTone
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * The setting that says whether one candidate of a directed cut-out campaign is cast with a toned backdrop: absent, blank or any word but
 * "off" means it is ([withBackdropTone]); "off" leaves the cells as cast (the replay of recorded answers, whose directions all have no tone, sets it so
 * that a recorded candidate is not sent to repair for missing a tone its cell did not ask for when it was recorded).
 */
const val LAYOUT_TONED_BACKDROP_SETTING = "LAYOUT_TONED_BACKDROP"

/** True when [word], the value of [LAYOUT_TONED_BACKDROP_SETTING], leaves the toned backdrop on: anything but "off", in any case. */
fun tonedBackdropOn(word: String?): Boolean = word?.trim()?.lowercase() != "off"

/** [cells] with the toned backdrop of [withBackdropTone] when [on], else as they are. */
internal fun backdropCells(
    cells: List<CandidateCell>,
    kind: PictureKind?,
    on: Boolean,
    densityOf: (Style) -> Density?,
    lightRoles: Set<Role>
): List<CandidateCell> = if (on) withBackdropTone(cells, kind, densityOf, lightRoles) else cells
