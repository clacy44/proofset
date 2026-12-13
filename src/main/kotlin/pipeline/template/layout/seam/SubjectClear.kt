package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.fit.PICTURE_FIT_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import kotlin.math.abs
import kotlin.math.roundToInt

/** The step in which the crop's focus is tried, from 0 to 1 on each axis. */
internal const val SUBJECT_FOCUS_STEP = 0.02

/** How far a box may lie outside the part of the window on the artboard and still be taken to lie in it. */
private const val SUBJECT_EDGE_TOLERANCE = 1e-9

/** A window side lying this many pixels or less from the artboard's border is not an inner side. */
private const val BORDER_TOLERANCE = 0.5

/**
 * Where the product's [subject] is drawn in [window] with [crop]: the subject's box in photograph pixels mapped through
 * the part of the photograph the renderer draws ([coverSource]). The same arithmetic as the picture rules' drawn
 * subject.
 */
internal fun subjectBox(subject: HeroSubject, window: Box, crop: Crop): Box {
    val source = coverSource(subject.width.toDouble(), subject.height.toDouble(), window, crop)
    val ratio = window.width / source.width

    return Box(
        x = window.x + (subject.x * subject.width - source.x) * ratio,
        y = window.y + (subject.y * subject.height - source.y) * ratio,
        width = subject.w * subject.width * ratio,
        height = subject.h * subject.height * ratio
    )
}

/** What a crop of the single photograph draws: the [crop] and the [box] the subject is drawn in with it. */
private class Option(val crop: Crop, val box: Box)

/** The two margins the crop is looked for with, in turn: the fit's and the rules'. */
private val margins = listOf(PICTURE_FIT_MARGIN, PICTURE_MIN_MARGIN)

/** Two gaps of this many pixels or less apart are taken to be the same one when the roomiest crop is chosen. */
private const val SAME_GAP = 1e-6

/**
 * The crop of the single photograph in [window] (on [artboard]) that is nearest to [base] and draws the [subject] clear of
 * the seam, or null when there is none. The zoom is [base]'s. A candidate puts the focus at each step of
 * [SUBJECT_FOCUS_STEP] on each axis ([base] itself too), and is clear when the drawn subject lies in the part of the
 * window on the artboard; lies, along each of [lines], at least the clearance beyond the photograph-side band over the
 * part of the seam it faces ([bandDepth], with the [riders], which ride the first line only); and leaves, on every
 * other inner side of the window, a gap of the margin's share of the window's width or height. The margin is first the
 * fit's ([PICTURE_FIT_MARGIN]), then the rules' ([PICTURE_MIN_MARGIN]). Of the clear candidates the nearest wins by the
 * sum of the changes of the two focus values, ties going to the lower focus y, then the lower focus x. A candidate that
 * draws the subject meeting a box of [avoid], grown by the clearance, is taken only when no clear candidate avoids them.
 */
internal fun clearCrop(
    window: Box,
    artboard: Box,
    base: Crop,
    subject: HeroSubject,
    lines: List<SeamLine>,
    riders: List<RiderSpec>,
    frame: Frame,
    avoid: List<Box> = emptyList()
): Crop? {
    val view = intersect(window, artboard) ?: return null
    val options = optionsOf(window, base, subject)

    return margins.firstNotNullOfOrNull { margin ->
        val clear = options.filter { fitsWindow(it.box, window, view, lines, frame, margin) && isClearOfSeam(it.box, lines, riders, frame) }

        preferring(clear, avoid, frame).firstOrNull()?.crop
    }
}

/**
 * The crop of the single photograph that leaves the [subject] the largest gap to the seam, for when none is clear
 * ([clearCrop]): of the candidates that put the subject in view and leave the margin on the other inner sides (the same
 * grid and the same two margins), the one whose smallest gap over [lines] is the largest, the gap being the distance
 * along the edge's normal from the edge to the subject's nearest side (0 when it meets the edge; a line whose span the
 * subject does not face is not counted). Ties go to the nearest to [base], then the lower focus y, then the lower focus x.
 * A candidate that draws the subject meeting a box of [avoid], grown by the clearance, is taken only when none avoids
 * them. Null when no candidate leaves the subject in view with the margin in either tier.
 */
internal fun roomiestCrop(
    window: Box,
    artboard: Box,
    base: Crop,
    subject: HeroSubject,
    lines: List<SeamLine>,
    frame: Frame,
    avoid: List<Box> = emptyList()
): Crop? {
    val view = intersect(window, artboard) ?: return null
    val options = optionsOf(window, base, subject)

    return margins.firstNotNullOfOrNull { margin ->
        val pool = preferring(options.filter { fitsWindow(it.box, window, view, lines, frame, margin) }, avoid, frame)
        var best: Option? = null
        var bestGap = 0.0

        for (option in pool) {
            val gap = smallestGap(option.box, lines)

            if (best == null || gap > bestGap + SAME_GAP) {
                best = option
                bestGap = gap
            }
        }

        best?.crop
    }
}

/** The crops with [base]'s zoom at every step of the focus, with the box the subject is drawn in, each shown once. */
private fun optionsOf(window: Box, base: Crop, subject: HeroSubject): List<Option> {
    val shown = mutableSetOf<Box>()

    return focusCrops(base)
        .filter { shown.add(coverSource(subject.width.toDouble(), subject.height.toDouble(), window, it)) }
        .map { Option(it, subjectBox(subject, window, it)) }
}

/** The options that do not meet a box of [avoid] grown by the clearance, or all of them when every one meets one. */
private fun preferring(options: List<Option>, avoid: List<Box>, frame: Frame): List<Option> {
    if (avoid.isEmpty())
        return options

    val room = CLEARANCE * frame.u
    val free = options.filter { option -> avoid.none { option.box.overlaps(it, room) } }

    return free.ifEmpty { options }
}

/** The smallest gap of [box] to the edge of any of [lines] whose span it faces; large when it faces none. */
private fun smallestGap(box: Box, lines: List<SeamLine>): Double =
    lines.filter { facedSpan(box, it.edge) != null }.minOfOrNull { gapToEdge(box, it.edge) } ?: Double.MAX_VALUE

/** The crops with [base]'s zoom at every step of the focus, [base] among them, the nearest to [base] first. */
private fun focusCrops(base: Crop): List<Crop> {
    val steps = (1.0 / SUBJECT_FOCUS_STEP).roundToInt()
    val crops = (0..steps).flatMap { x -> (0..steps).map { y -> Crop(x * SUBJECT_FOCUS_STEP, y * SUBJECT_FOCUS_STEP, base.zoom) } }

    return (listOf(base) + crops).sortedWith(
        compareBy<Crop> { abs(it.focusX - base.focusX) + abs(it.focusY - base.focusY) }
            .thenBy { it.focusY }
            .thenBy { it.focusX }
    )
}

/**
 * Whether the drawn subject [box] lies in the part [view] of [window] on the artboard, and leaves, on every inner side of
 * the window that no seam lies on, a gap of the share [margin] of the window's width or height.
 */
private fun fitsWindow(box: Box, window: Box, view: Box, lines: List<SeamLine>, frame: Frame, margin: Double): Boolean {
    val inView =
        box.x >= view.x - SUBJECT_EDGE_TOLERANCE &&
        box.y >= view.y - SUBJECT_EDGE_TOLERANCE &&
        box.x + box.width <= view.x + view.width + SUBJECT_EDGE_TOLERANCE &&
        box.y + box.height <= view.y + view.height + SUBJECT_EDGE_TOLERANCE

    if (!inView)
        return false

    val seamSides = lines.map { it.edge.side }.toSet()
    val gaps = mapOf(
        EdgeSide.LEFT to (box.x - window.x) / window.width,
        EdgeSide.RIGHT to (window.x + window.width - box.x - box.width) / window.width,
        EdgeSide.TOP to (box.y - window.y) / window.height,
        EdgeSide.BOTTOM to (window.y + window.height - box.y - box.height) / window.height
    )
    val inner = mapOf(
        EdgeSide.LEFT to (window.x > BORDER_TOLERANCE),
        EdgeSide.RIGHT to (window.x + window.width < frame.width - BORDER_TOLERANCE),
        EdgeSide.TOP to (window.y > BORDER_TOLERANCE),
        EdgeSide.BOTTOM to (window.y + window.height < frame.height - BORDER_TOLERANCE)
    )

    return gaps.all { (side, gap) -> side in seamSides || !inner.getValue(side) || gap >= margin }
}

/**
 * Whether the drawn subject [box] lies, along each of [lines] whose span it faces, at least the clearance beyond the
 * photograph-side band over the part of the seam it faces ([bandDepth], with the [riders], which ride the first line only).
 */
private fun isClearOfSeam(box: Box, lines: List<SeamLine>, riders: List<RiderSpec>, frame: Frame): Boolean =
    lines.withIndex().all { (i, line) ->
        val span = facedSpan(box, line.edge) ?: return@all true
        val band = bandDepth(line, if (i == 0) riders else emptyList(), span.start, span.endInclusive, frame)

        gapToEdge(box, line.edge) >= band + CLEARANCE * frame.u
    }

/**
 * The crop the single photograph of [layout] is drawn with: the template's own ([spec]'s focus and zoom) unless the
 * content knows where the product is in the photograph (its hero subject), there is no product cut, and the layout has
 * a seam on an unmasked window. Then it is the [clearCrop] that draws the product clear of the seam's planned band; when
 * none is clear, the [roomiestCrop], which leaves the product the largest gap, for the seam then to yield to
 * ([seamYield]); and the template's own only when no candidate keeps the product in view. The badge the builder has
 * placed (turned, as it covers) is kept off by the crop where a candidate can; a builder that has not yet placed the
 * copy ([placeCopy]) has none to keep off, so the answer is final only once the copy is placed. A [spec] marked exact (a story anchor that
 * the story's law measured and the meter confirmed, HeroSpec.exact) is drawn as given: moving it clear of the seam would undo the anchor
 * that was measured to stand the product whole, so the crop is its own focus and zoom. This is the one place
 * the crop is decided: the builder, the seam's placement and the fit's [heroCropAt] all ask it.
 */
internal fun LayoutBuilder.heroCrop(spec: HeroSpec, layout: ClassLayout): Crop {
    val base = Crop(spec.focusX, spec.focusY, spec.zoom)
    val subject = content.heroSubject
    val seam = layout.seam

    if (spec.exact || subject == null || content.product != null)
        return base

    // A strip of a directed template shows the located product whole: its picture is set from the product's box, whatever banner (the family's own too) the strip is.
    if (options.stripProductWhole && template.directed && seam == null && aspectClassOf(format.width, format.height) == AspectClass.STRIP)
        return stripWholeCrop(frame.box(spec.box), base, subject) ?: base

    if (seam == null)
        return base

    val lines = seamLines(seam, layout.hero, frame)

    if (lines.isEmpty())
        return base

    val window = frame.box(spec.box)
    val artboard = Box(
        x = 0.0,
        y = 0.0,
        width = frame.width,
        height = frame.height
    )
    val riders = drawnRiders(seam, lines.first(), frame)
    val avoid = layers.filterIsInstance<Layer.Badge>().map { turned(layerBox(it), it.rotation) }

    return clearCrop(window, artboard, base, subject, lines, riders, frame, avoid)
        ?: roomiestCrop(window, artboard, base, subject, lines, frame, avoid)
        ?: base
}
