package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.asset.image.InspectedImage
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome

/**
 * A cut-out Photoroom's answer made, ready to save: the [made] cut-out with its facts, its [picture] as the library takes
 * it, the milliseconds the call took ([ms]), the service's [uncertainty] score when it gave one, and a [warning] to show
 * beside it when one is due.
 */
class PhotoroomCut(
    val made: CutOutcome.CutOut,
    val picture: InspectedImage,
    val ms: Long,
    val uncertainty: Double?,
    val warning: String?
)
