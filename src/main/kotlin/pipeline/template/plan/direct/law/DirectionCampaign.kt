package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.awt.Color

/**
 * What the laws must know of the campaign besides the direction: the [name] and the [idea] the plan carries, and the
 * [type], the family the plan builds on (it supplies the type sizes and the logo and badge sizes, and decides which
 * cells the logo takes). The [pictureKind] is what the campaign's picture is, as the studio measures it (the kind of its
 * PictureFacts): the laws treat a [PictureKind.PACK_SHOT] as the product itself (PackShotLaw.kt), and every other kind, and
 * null where the studio does not know it, as they always did. The [colors] are the color of each role of the brand's kit: the law
 * of the device floor (DeviceContrast.kt) reads a rider's drawn color from them, and does nothing when there are none. [located] is true when the
 * campaign's picture is a scene whose product the studio located: a tone would recolor that product, so the laws never tone it (PictureToneLaw.kt).
 */
data class DirectionCampaign(
    val name: String,
    val idea: String,
    val type: PlanType,
    val pictureKind: PictureKind? = null,
    val colors: Map<Role, Color> = emptyMap(),
    val located: Boolean = false
)
