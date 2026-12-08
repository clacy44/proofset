package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The devices a plan adds to the two banner shapes, which the family lays out itself (PlanBanner.kt). The family keeps
 * its words, picture and logo boxes; a plan adds up to [MAX_BANNER_PANELS] decoration panels per shape, in twelfths of
 * the banner artboard, the look of its button and a choice of badge. The studio leaves out any device that would meet
 * the words, the button, the logo, the badge or the product, so a device never decides whether a plan passes. A shape
 * left out keeps the family's own banner.
 */
@Serializable
data class PlanBanners(
    val wide: BannerDevices? = null,
    val strip: BannerDevices? = null
)

/**
 * The family's own decoration in a banner: keep leaves it as it is; drop takes out the shapes in the color of the
 * family's button (a stripe, a sun), keeping those that make the ground.
 */
@Serializable
enum class FamilyDecor {
    @SerialName("keep") KEEP,
    @SerialName("drop") DROP,
}

/** The button of a banner: the family's own, or the corners and icon of the plan's button for the landscape shape. */
@Serializable
enum class BannerButton {
    @SerialName("family") FAMILY,
    @SerialName("plan") PLAN,
}

/**
 * The badge of a banner: the family's own, none, or a level pill at the right edge of a wide banner (never on a strip).
 */
@Serializable
enum class BannerBadge {
    @SerialName("family") FAMILY,
    @SerialName("none") NONE,
    @SerialName("pill") PILL,
}

/** The devices of one banner shape; [panels] are drawn in this order, over the family's own shapes. */
@Serializable
data class BannerDevices(
    val panels: List<Panel>,
    val familyDecor: FamilyDecor = FamilyDecor.KEEP,
    val button: BannerButton = BannerButton.FAMILY,
    val badge: BannerBadge = BannerBadge.FAMILY
)

/** The most decoration panels a banner shape may hold. */
const val MAX_BANNER_PANELS = 4
