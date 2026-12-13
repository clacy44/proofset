package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import java.awt.Color

/** How a logo stands on what lies under it: drawn bare, or on a plate. */
internal enum class LogoTreatment { BARE, PLATE }

/** The sentence that says the plan asked for a plate under the logo and the build left it out, because the logo can be read on the flat color it stands on. */
internal const val LOGO_BARE_NOTE = "The logo is drawn without the plate the plan asked for: it can be read on the flat color it stands on."

/**
 * The one decision of whether a logo takes a plate, made by every path that places a logo, from the logo's ink and what lies under its box alone, so that the same ground gives the
 * same treatment at every size of a design. [grounds] are the flat colors under the logo's box (a panel, the page, a scrim that is solid there), or null where a photograph lies under any part of it.
 * - On a flat ground the logo is bare where its ink can be read on every color of it by the floor the review holds for a logo ([isReadable]); a logo with a ground of its own is read on any
 *   ground, also on one it cannot be told from, so it needs no plate and no ring. Where the ink cannot be read it takes a plate.
 * - On a photograph nothing is measured: a directed design takes a plate where the logo's box lies over the picture's window ([overPicture]), and any other design draws the logo bare.
 */
internal fun logoTreatment(ink: LogoInk?, grounds: List<Color>?, directed: Boolean, overPicture: Boolean): LogoTreatment = when {
    grounds != null -> if (ink == null || isReadable(ink, grounds)) LogoTreatment.BARE else LogoTreatment.PLATE
    directed && overPicture -> LogoTreatment.PLATE
    else -> LogoTreatment.BARE
}
