package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.math.abs

// The exact placement of a full photograph. A named focus puts a product that stands in the middle of its photograph wherever the scrim goes; the anchors between the names are never
// tried by name. Here the placement is found by arithmetic over the pictures' located boxes: no document is built, the windows were read from one.

/** One placement of a full photograph: the [zoom], in percent, and the exact point of the photograph ([anchorX], [anchorY], fractions of its width and height) the window is centered on. */
internal class FullPlacement(
    val zoom: Int,
    val anchorX: Double,
    val anchorY: Double
) {

    /** The crop the builder draws for this placement. */
    val crop: Crop = Crop(anchorX, anchorY, zoom / 100.0)
}

/**
 * The crop the plan's exact anchor of [shape] draws at [format] ([LayoutPlan.pictureAnchors]), which every size of the class draws whatever pair of named focus and zoom is asked about; null for a class with no
 * anchor, for a class whose picture is not over the whole artboard, and for the story where the template has one (the story has its own crop). A template with no story lays it as the virtual frame of the class
 * its frame falls in ([layoutClassOf]), which draws the anchor as every other size of that class does.
 */
internal fun placementCropAt(accepted: AcceptedPlan, shape: AspectClass, format: Format): Crop? {
    val anchor = placedAnchor(accepted, shape) ?: return null

    if (format.safeArea != null && (accepted.template.story != null || layoutClassOf(accepted.template, format) != shape))
        return null

    return Crop(anchor.x, anchor.y, (accepted.plan.layouts[shape]?.picture?.zoom ?: return null) / 100.0)
}

/**
 * The sizes the placement of a class is read in: every size with no safe area, and the story as well where [template] has none of its own, since it is then laid as the virtual frame of the class its frame
 * falls in and draws that class's anchor ([placementCropAt]). A template with a story of its own lays it from the tall layout with a crop of its own, which the story's law decides.
 */
internal fun placementSizes(formats: List<Format>, template: Template): List<Format> = formats.filter { it.safeArea == null || template.story == null }

/** The exact anchor the plan keeps for [shape] when its photograph is still over the whole artboard (the clearing placed it there); null otherwise. */
internal fun placedAnchor(accepted: AcceptedPlan, shape: AspectClass): PictureAnchor? {
    val anchor = accepted.plan.pictureAnchors?.get(shape) ?: return null

    return anchor.takeIf { accepted.plan.layouts[shape]?.picture?.area == Area(0, 0, GRID, GRID) }
}

/** How far the anchor lies from [focus], the direction's own focus point. */
private fun FullPlacement.distanceTo(focus: Pair<Double, Double>): Double = abs(anchorX - focus.first) + abs(anchorY - focus.second)

/**
 * True when, drawn with [crop], the located product of every one of [pictures] stands whole in every one of [windows] that judges it, with the margin its padded box [padded] gives it,
 * clear of the whole extent of the scrim of the window (its fade, to its far end, included: the padded box counts as covered by any scrim at all), and covered by what lies over the picture
 * (the logo's plate, the badge, the words) by no more than the picture rules allow.
 */
internal fun standsClear(windows: List<HeroWindow>, pictures: List<LabeledFacts>, padded: List<LabeledFacts>, crop: Crop): Boolean = windows.all { window ->
    pictures.indices.filter { window.judges(pictures[it]) }.all { index ->
        val around = measureHero(heroWindow = window, picture = padded[index], crop = crop, alone = true, sampled = false)

        around.cut <= EPSILON && !window.scrimOver(around.drawn) && measureHero(heroWindow = window, picture = pictures[index], crop = crop, alone = true).let {
            it.masked <= 0.0 && it.covered <= PICTURE_MAX_COVERED
        }
    }
}

/**
 * The placements that stand every product clear ([standsClear]) in [windows], the least zoom first (from [from] up to [to] in steps of [FIT_ZOOM_STEP], [from] itself first) and, at a
 * zoom, the anchor nearest [focus], the direction's own focus point, first; the anchors tried are the multiples of [ANCHOR_STEP] of the free travel on each axis. Lazy: the caller takes
 * the first it can use.
 */
internal fun fullPlacements(
    windows: List<HeroWindow>,
    pictures: List<LabeledFacts>,
    padded: List<LabeledFacts>,
    from: Int,
    to: Int,
    focus: Pair<Double, Double>
): Sequence<FullPlacement> {
    val anchors = anchorGrid(ANCHOR_STEP)

    return generateSequence(from) { it + FIT_ZOOM_STEP }
        .takeWhile { it <= to }
        .flatMap { zoom ->
            anchors.map { (x, y) -> FullPlacement(zoom, x, y) }.sortedBy { it.distanceTo(focus) }.asSequence().filter { standsClear(windows, pictures, padded, it.crop) }
        }
}
