package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.opacityAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.samplePoints

/**
 * The opacity, as a share, under which a scrim is not seen on a product: the far end of a fade, whose last pixels are all but clear.
 * The picture rules call a product covered from MIN_COVER_OPACITY up; the
 * clearing of a full photograph asks for more, since the eye sees a product dimmed by a fade long before that.
 */
internal const val SCRIM_SEEN = 0.01

/** The slot prefix of a plan's panels, the scrim among them; the logo's plate and the badge are not panels. */
private const val PANEL_SLOT = "panel-"

/**
 * True when some panel drawn over the picture of [this] window with a fill (a scrim, a fade included, at any opacity of [SCRIM_SEEN]
 * and more) lies over a point sampled in [box], which is a product's box on the artboard. Only the clearing of a full photograph
 * asks this; the cover rule of the picture rules (hides) is another.
 */
internal fun HeroWindow.scrimOver(box: Box): Boolean {
    val points = samplePoints(box)

    return over.filterIsInstance<Layer.Shape>().filter { it.slot.orEmpty().startsWith(PANEL_SLOT) }.any { scrim ->
        val fill = scrim.fill
        val outline = outlineOf(scrim)

        fill != null && points.any { outline.contains(it) && opacityAt(fill, boxOf(scrim), it) * scrim.opacity >= SCRIM_SEEN }
    }
}
