package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutSetupOf
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.drawnSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.hides
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.samplePoints
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The exact anchor of the story's crop. The story inherits the tall layout's named focus, which on a flat window puts a product that stands in the middle of its
// photograph at the window's top or cuts it at its foot; the anchors between are never tried by name. Here the anchor is found by arithmetic: for a window and a zoom, the
// anchors at which every picture's located product stands whole in the part of the window the seam leaves, clear of the bands the apps cover, and under the layers that lie
// over the picture by no more than the picture rules allow. No document is built.

/** The step, in fractions of the photograph, in which the anchor is tried on each axis. */
internal const val ANCHOR_STEP = 0.05


/** The share of a product that may lie outside the part of the window that is drawn and still count as whole (a pixel or two of rounding). */
private const val WHOLE_TOLERANCE = 0.002

/** The zooms the story's crop may take (100 to 130, as the crops of the law do). */
internal val ANCHOR_ZOOMS: List<Int> = listOf(100, 110, 120, 130)

/**
 * Where a story's picture is drawn and what lies over it: the [window] on the [artboard], the head band of [safeTop] px and the foot band of [safeBottom] px the apps cover,
 * the [over] layers that cover what lies under them (the logo's plate, the badge, the riders, the words), and [seamClear], which says whether the builder keeps a crop of
 * a picture as it is (the builder moves a crop that would draw the product into the seam's band, [clearCrop]).
 */
internal class AnchorPlace(
    val window: Box,
    val artboard: Box,
    val safeTop: Double,
    val safeBottom: Double,
    val over: List<Layer>,
    /** The layers over each located picture's product, in the order of the pictures: a picture's own document draws its own plate, badge and riders; where a picture has no list here [over] stands for it. */
    val overEach: List<List<Layer>> = emptyList(),
    /** The air a product keeps from each band's line, in px: each band is read grown by it (the floor the logo's plate keeps from a band). */
    val air: Double = 0.0,
    val seamClear: (LabeledFacts, Crop) -> Boolean
) {

    /** The part of the window that lies on the artboard. */
    val view: Box = Box(
        max(window.x, artboard.x),
        max(window.y, artboard.y),
        max(0.0, min(window.x + window.width, artboard.x + artboard.width) - max(window.x, artboard.x)),
        max(0.0, min(window.y + window.height, artboard.y + artboard.height) - max(window.y, artboard.y))
    )
}

/** What one anchor does to every picture of the campaign: the worst of each number over the pictures. */
internal class AnchorReading(
    val focusX: Double,
    val focusY: Double,
    val zoom: Int,
    /** True when every product's box lies whole in the part of the window that is drawn. */
    val whole: Boolean,
    /** The largest share of a product's height that lies in a band the apps cover. */
    val platform: Double,
    /** The largest share of a product's box that the layers over the picture cover. */
    val covered: Double,
    /** True when the builder keeps this crop for every picture; null when it was not asked, because the anchor fails an earlier test (the builder's test is the dearest). */
    val seam: Boolean?
) {

    /** True when the anchor stands every product whole, clear of the bands, covered by no more than the picture rules allow, and kept by the builder. */
    val clean: Boolean get() = whole && seam == true && platform <= PLATFORM_NONE && covered <= PICTURE_MAX_COVERED

    /** The crop of the story that carries this anchor, with [focus] as its named focus (the direction's own, which the anchor replaces). */
    fun cropWith(focus: PictureFocus): StoryCrop = StoryCrop(focus, zoom, focusX, focusY)

    /** How far the anchor lies from [focus], the direction's own focus point. */
    fun distanceTo(focus: Pair<Double, Double>): Double = abs(focusX - focus.first) + abs(focusY - focus.second)
}

private fun share(box: Box, within: Box): Double {
    val area = box.width * box.height

    if (area <= 0.0)
        return 1.0

    val overlap = max(0.0, min(box.x + box.width, within.x + within.width) - max(box.x, within.x)) * max(0.0, min(box.y + box.height, within.y + within.height) - max(box.y, within.y))

    return overlap / area
}

/** The share of [box] that the layers [over] the picture hide, as the picture rules count it ([hides] at the points sampled over the box). */
private fun coveredShare(box: Box, over: List<Layer>): Double {
    val near = over.filter { layer -> layerBox(layer).let { it.x < box.x + box.width && it.x + it.width > box.x && it.y < box.y + box.height && it.y + it.height > box.y } }

    if (near.isEmpty())
        return 0.0

    val points = samplePoints(box)

    return points.count { point -> near.any { hides(it, point) } }.toDouble() / points.size
}

private fun bandShare(box: Box, from: Double, to: Double): Double = max(0.0, min(box.y + box.height, to) - max(box.y, from))

/**
 * The reading of the anchor ([focusX], [focusY]) at [zoom] for the located [pictures] in [place]: where each product is drawn ([drawnSubject] over [coverSource], the picture
 * rules' own arithmetic), whether it lies whole in the window's drawn part, how much of it lies under a band and under a layer over the picture, and whether the builder keeps the crop.
 */
internal fun anchorReading(pictures: List<LabeledFacts>, place: AnchorPlace, zoom: Int, focusX: Double, focusY: Double): AnchorReading {
    val crop = Crop(focusX, focusY, zoom / 100.0)
    val footEdge = place.artboard.height - place.safeBottom
    var whole = true
    var platform = 0.0
    var covered = 0.0
    val boxes = mutableListOf<Box>()
    val owners = mutableListOf<Int>()

    var located = -1

    for (picture in pictures) {
        val facts = picture.facts
        val subject = facts.subject ?: continue
        located++
        val drawn = drawnSubject(facts, subject, place.window, coverSource(facts.width.toDouble(), facts.height.toDouble(), place.window, crop))

        if (share(drawn, place.view) < 1.0 - WHOLE_TOLERANCE)
            whole = false

        platform = max(platform, (bandShare(drawn, 0.0, place.safeTop + place.air) + bandShare(drawn, footEdge - place.air, place.artboard.height)) / drawn.height)
        boxes += drawn
        owners += located
    }

    // The cover is sampled only for an anchor that is whole and clear of the bands: it is the dear measure after the seam's.
    if (whole && platform.coerceIn(0.0, 1.0) <= PLATFORM_NONE)
        covered = boxes.indices.maxOfOrNull { coveredShare(boxes[it], place.overEach.getOrNull(owners[it]) ?: place.over) } ?: 0.0

    val platformShare = platform.coerceIn(0.0, 1.0)
    val passes = whole && platformShare <= PLATFORM_NONE && covered <= PICTURE_MAX_COVERED
    val seam = if (passes) pictures.filter { it.facts.subject != null }.all { place.seamClear(it, crop) } else null

    return AnchorReading(focusX, focusY, zoom, whole, platformShare, covered, seam)
}

/** The anchors tried: every multiple of [step] (in steps of [ANCHOR_STEP], unless a caller asks for a finer one) from 0 to 1 on each axis. */
internal fun anchorGrid(step: Double = ANCHOR_STEP): List<Pair<Double, Double>> {
    val steps = (1.0 / step).roundToInt()

    return (0..steps).flatMap { x -> (0..steps).map { y -> x * step to y * step } }
}

/**
 * The readings of every anchor of [anchorGrid] at [zoom] that stand every product of [pictures] whole in [place], the seam leaving the crop as it is, each reading with its numbers;
 * the clean ones among them sorted nearest [focus] first (the direction's own focus point).
 */
internal fun anchorReadings(pictures: List<LabeledFacts>, place: AnchorPlace, zoom: Int, focus: Pair<Double, Double>, step: Double = ANCHOR_STEP): List<AnchorReading> =
    anchorGrid(step).map { (x, y) -> anchorReading(pictures, place, zoom, x, y) }.sortedBy { it.distanceTo(focus) }

/** The clean anchors of [anchorReadings]. */
internal fun cleanAnchors(pictures: List<LabeledFacts>, place: AnchorPlace, zoom: Int, focus: Pair<Double, Double>): List<AnchorReading> =
    anchorReadings(pictures, place, zoom, focus).filter { it.clean }

/**
 * The place of the story drawn by [template] at [format] ([layoutSetupOf]: the story's layout in the tall class's place): its window and the bands of the format's safe area, with [over] the layers
 * that lie over the picture. The seam is not asked: an anchor the meter confirms is drawn as given (the builder does not move the crop of a story that has one, HeroSpec.exact), and the layers of the
 * seam are among [over] as they are drawn. Null when the story has no picture window.
 */
internal fun anchorPlaceOf(template: Template, format: Format, over: List<Layer>, overEach: List<List<Layer>> = emptyList()): AnchorPlace? {
    val setup = layoutSetupOf(template, format)
    val frame = frameOf(setup.format)
    val hero = setup.template.layouts[AspectClass.TALL]?.hero ?: return null
    val safe = safeAreaOf(format)

    return AnchorPlace(frame.box(hero.box), Box(0.0, 0.0, frame.width, frame.height), safe.top, safe.bottom, over, overEach, plateEdgeFloor(min(format.width, format.height).toDouble())) { _, _ -> true }
}
