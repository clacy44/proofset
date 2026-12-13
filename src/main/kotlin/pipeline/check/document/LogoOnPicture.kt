package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder

/** The sentence said of a logo that stands on a photograph, where its contrast cannot be measured. */
internal const val LOGO_ON_PICTURE = "The logo stands on the photograph, where its contrast is not measured: look at it."

/**
 * The logos that [logoReadable] cannot measure because a photograph lies under them: each is said as a check that was not made, so that a
 * logo moved off its plate onto the photograph does not drop out of the review without a word. A logo with a flat ground under it is
 * measured by [logoReadable] and has no outcome here.
 */
internal fun logoNotMeasured(input: CheckInput): List<CheckOutcome> =
    input.shown.filterIsInstance<Layer.Logo>().mapNotNull { layer ->
        val drawn = input.metrics(layer)?.bounds ?: return@mapNotNull null
        val below = input.shown.takeWhile { it !== layer }
        val onPicture = below.filterIsInstance<Layer.Image>().any { it.boxed().meets(drawn) }

        val measurable = flatGroundsUnder(below, drawn, input.renderContext.tokens) != null

        if (onPicture && !measurable) notChecked("logo_readable", LOGO_ON_PICTURE, layer.id) else null
    }

private fun Layer.boxed(): Box = Box(x, y, width, height)

private fun Box.meets(other: Box): Boolean =
    x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height
