package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.limitRatio
import io.github.clacy44.creative.pipeline.render.color.missedRatio
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.awt.Color

/** The contrast, to 1, the drawn color of a thin band, an outline or dots must reach against the ground: a small mark nobody sees is none. */
internal const val DEVICE_FLOOR = 3.0

/** The contrast the drawn color of a swath must reach against the ground: paint on a ground is seen at what a regular band is, 2 to 1 (the orange brush of a design on a pale ground is 2.27 and shows; a dark gray stroke at 1.86 on a near-black one does not). */
internal const val SWATH_FLOOR = 2.0

/** The contrast the drawn color of a regular band must reach against the ground. */
internal const val REGULAR_BAND_FLOOR = 2.0

/** The contrast the drawn color of a wide band must reach: a large device is seen at what the references draw them at (1.2 to 2.5). */
internal const val WIDE_BAND_FLOOR = 1.5

/** The contrast the drawn color of a ghost must reach: a large, tone-on-tone device. */
internal const val LARGE_DEVICE_FLOOR = 1.3

/** The opacity, in percent, is raised in steps of this many. */
private const val OPACITY_STEP = 5

/** The most opacity, in percent. */
private const val FULL_OPACITY = 100

/** The roles the law may write for a rider that is under its floor, after the role the direction named: the accent is never among them. */
private val substitutes = listOf(Role.SECONDARY, Role.PRIMARY, Role.INK, Role.SURFACE)

/**
 * The floor of [rider], by its written weight or kind, constant across the sizes so that a size set keeps one color: a thin band, an
 * outline and dots [DEVICE_FLOOR], a swath [SWATH_FLOOR], a regular band [REGULAR_BAND_FLOOR], a wide band [WIDE_BAND_FLOOR], a ghost
 * [LARGE_DEVICE_FLOOR]; null for one the law leaves alone: an echo lies on the photograph, in the ground's own color.
 */
internal fun deviceFloorOf(rider: RiderDirection): Double? = when (rider.kind) {
    RiderKind.ECHO -> null
    RiderKind.GHOST -> LARGE_DEVICE_FLOOR
    RiderKind.SWATH -> SWATH_FLOOR
    RiderKind.BAND -> when (rider.weight) {
        RiderWeight.THIN -> DEVICE_FLOOR
        RiderWeight.REGULAR -> REGULAR_BAND_FLOOR
        RiderWeight.WIDE -> WIDE_BAND_FLOOR
    }
    else -> DEVICE_FLOOR
}

/**
 * The accent as the last role for a rider that is paint (a swath, dots) and that no other role lifts to [floor]: the accent at the least opacity, in steps of [OPACITY_STEP], that reaches it, so
 * that the mark is seen and no louder than it has to be. Null for a rider that is not paint, one already in the accent, or a brand whose accent is the ground's color or does not reach the floor.
 */
private fun accentPaint(rider: RiderDirection, colors: Map<Role, Color>, ground: Color, floor: Double): Pair<Role, Int>? {
    val accent = colors[Role.ACCENT]

    if (rider.kind !in paintKinds || rider.color == Role.ACCENT || accent == null || accent == ground)
        return null

    val opacity = generateSequence(OPACITY_STEP) { if (it >= FULL_OPACITY) null else minOf(FULL_OPACITY, it + OPACITY_STEP) }
        .firstOrNull { contrastRatio(drawnOver(accent, it, ground), ground) >= floor }

    return opacity?.let { Role.ACCENT to it }
}

/** [color] at [opacity] percent over [ground], as the renderer composes it. */
private fun drawnOver(color: Color, opacity: Int, ground: Color): Color {
    val share = opacity / FULL_OPACITY.toDouble()

    fun mix(front: Int, back: Int): Int = Math.round(front * share + back * (1 - share)).toInt()

    return Color(mix(color.red, ground.red), mix(color.green, ground.green), mix(color.blue, ground.blue))
}

/**
 * The direction with the riders that are drawn made visible, when the campaign carries the brand's colors ([DirectionCampaign.colors]; with
 * none the law does nothing). The color of each band, ghost, outline, swath and dots, as the laws will draw it ([riderOf], which rewrites
 * paint in the surface to the accent) at its opacity over the color of the ground, must reach the floor of its weight or kind ([deviceFloorOf]) against that ground. Under it, the first role that reaches it is written, in the order the direction's own role, the secondary, the primary, the ink
 * and the surface; never the ground's role or a role of the ground's own color, never the accent unless the direction named it, and never the
 * surface for paint (a paint in the surface is rewritten to the accent). When no role reaches it the opacity is raised in steps of
 * [OPACITY_STEP] up to 100, each step trying the roles in that order; then a swath or dots are written in the accent at the least opacity that reaches it ([accentPaint]); when still none does the rider is left out. [notes] says each change and
 * why. Only the riders a layout draws are judged: those of a split, and the paint of an inset or of a full photograph, judged against the ground's role, which the scrim's panel and every window's ground take.
 */
internal fun Resolved.contrasted(campaign: DirectionCampaign, notes: MutableList<LawNote>): Resolved {
    val colors = campaign.colors
    val groundColor = colors[direction.ground]

    if (groundColor == null)
        return this

    val groundWord = direction.ground.name.lowercase()
    val riders = mutableListOf<RiderDirection>()

    for (rider in direction.riders) {
        val floor = deviceFloorOf(rider)
        val drawn = riderOf(rider, direction.ground)
        val judged = floor != null && (direction.arrangement == Arrangement.SPLIT || rider.kind in paintKinds)
        val own = colors[drawn.color]

        if (!judged || floor == null || own == null || contrastRatio(drawnOver(own, drawn.opacity, groundColor), groundColor) >= floor) {
            riders += rider
            continue
        }

        val before = contrastRatio(drawnOver(own, drawn.opacity, groundColor), groundColor)
        val roles = (listOf(rider.color) + substitutes).distinct().filter { role ->
            val color = colors[role]

            color != null && role != direction.ground && color != groundColor &&
                (role != Role.ACCENT || role == rider.color) && !(role == Role.SURFACE && rider.kind in paintKinds)
        }
        val opacities = generateSequence(drawn.opacity) { if (it >= FULL_OPACITY) null else minOf(FULL_OPACITY, it + OPACITY_STEP) }
        val found = opacities.flatMap { opacity -> roles.asSequence().map { role -> role to opacity } }.firstOrNull { (role, opacity) ->
            contrastRatio(drawnOver(checkNotNull(colors[role]), opacity, groundColor), groundColor) >= floor
        } ?: accentPaint(rider, colors, groundColor, floor)
        val kind = rider.kind.directionWord()
        val needs = "under the ${limitRatio(floor, 2)} to 1 a drawn device needs"

        if (found == null) {
            notes += LawNote(null, "The $kind is left out of every size: no color of the brand reaches ${limitRatio(floor, 2)} to 1 against the $groundWord ground.")
            continue
        }

        val (role, opacity) = found
        val moved = opacity != drawn.opacity
        // The ratio quoted was measured on the role the laws draw the written paint in ([riderOf]), so that role is the one the sentence names.
        val roleWord = drawn.color.name.lowercase()

        val words = when {
            role != rider.color && moved -> "The $kind is written in the ${role.name.lowercase()} at $opacity percent: in the $roleWord it is ${missedRatio(before, floor, 2)} to 1 against the $groundWord ground, $needs."
            role != rider.color -> "The $kind is written in the ${role.name.lowercase()}: in the $roleWord it is ${missedRatio(before, floor, 2)} to 1 against the $groundWord ground, $needs."
            else -> "The $kind is written at $opacity percent: at ${drawn.opacity} percent it is ${missedRatio(before, floor, 2)} to 1 against the $groundWord ground, $needs."
        }

        notes += LawNote(null, words)
        riders += rider.copy(color = role, opacity = if (moved) opacity else rider.opacity)
    }

    return Resolved(direction.copy(riders = riders), placements, packShot)
}
