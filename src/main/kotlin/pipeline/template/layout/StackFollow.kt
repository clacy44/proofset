package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLayers
import kotlin.math.max

/** How far under the last item of the words a stack that follows them starts, as a share of the short side: the logo's gap. */
internal const val FOLLOW_GAP = 0.025

/**
 * The least gap, in px, under the last item of the words that a stack following them keeps: at a narrow frame the share of the short side is only a few px (3 px
 * at a skyscraper 120 px wide), which left the legal line against the button; about the height of a line of the legal's own text and a half.
 */
internal const val FOLLOW_GAP_FLOOR_PX = 10.0

/** The floor under the button that the legal line of this build keeps: [FOLLOW_GAP_FLOOR_PX] where the words are polished ([BuildOptions.polishWords]), else none. */
internal fun LayoutBuilder.legalFloor(): Double = if (options.polishWords) FOLLOW_GAP_FLOOR_PX else 0.0

/**
 * Whether the photograph's window lies on the top half of an upright frame of a directed template: the words stand under it, and what
 * follows them (the button of its own, the legal line) belongs right under them and not at the frame's foot.
 */
private fun LayoutBuilder.windowOnTop(): Boolean {
    if (!template.directed || frame.height < UPRIGHT_RATIO * frame.width)
        return false

    val window = layers.filterIsInstance<Layer.Image>().firstOrNull { it.visible && (it.slot == "hero" || it.slot == "backdrop") } ?: return false

    return window.y + window.height / 2 < frame.height / 2
}

/**
 * Whether the words of this build stand grouped in a skyscraper's column ([groupedGaps]): what follows them then belongs under them wherever the window is, since a
 * grouped block with its legal line at the column's foot is not grouped.
 */
private fun LayoutBuilder.groupsFollower(): Boolean =
    template.directed && options.groupSkyscrapers && aspectClassOf(format) == AspectClass.SKYSCRAPER

/**
 * The foot of the button, set in a stack of its own, that stands above [stack] (whose first item is set at [top]) in its columns, so that the legal line follows it where the
 * button does not belong to the words' stack; null when none does.
 */
private fun LayoutBuilder.buttonAbove(stack: StackSpec, top: Double): Double? {
    if (stack.items.any { it.slot == "cta" })
        return null

    val column = frame.box(stack.box)

    return layers.filterIsInstance<Layer.Cta>().filter { it.visible && it.y + it.height <= top + 0.5 && it.x < column.x + column.width && column.x < it.x + it.width }
        .maxOfOrNull { it.y + it.height }
}

/**
 * The boxes, as they will be drawn, that the follower must not be moved onto and that are not placed yet when the copy is: the seam's wedge and its riders (placeSeam sets them after
 * the copy) and the logo's plate (addLogoPlate does, where the logo needs one or stands over the picture). They are read from the plan and not from the layers: [seamLayers] on the layout's seam and
 * window holds every rider the plan writes, also one that the build leaves out later, so that the follower stays rather than moves onto a rider; the plate's box is the logo with the plate's full
 * reach, the plate being cut back from it. The photographs are placed before the copy and are read from the layers ([crossesBand]).
 */
internal fun LayoutBuilder.plannedBoxes(layout: ClassLayout): List<Box> {
    val seam = seamLayers(layout.seam, layout.hero, frame).filter { it.visible }.map { Box(x = it.x, y = it.y, width = it.width, height = it.height) }
    val plate = logoBox?.takeIf { logoNeedsPlate }?.let { platedBox(it) }

    return seam + listOfNotNull(plate)
}

/**
 * Whether a layer of the picture or its edge lies in the band, as wide as [stack]'s column, that the stack would cross moving up from [top] to [wanted]: a visible
 * photograph whose edge is in it, or the seam's wedge or riders, or the logo's plate ([plannedBoxes]). The follower then stays where the plan put it.
 */
internal fun LayoutBuilder.crossesBand(stack: StackSpec, layout: ClassLayout, wanted: Double, top: Double): Boolean {
    val column = frame.box(stack.box)
    val band = Box(
        x = column.x,
        y = wanted,
        width = column.width,
        height = top - wanted
    )

    val photograph = layers.filterIsInstance<Layer.Image>().any {
        val meets = it.visible && band.overlaps(Box(x = it.x, y = it.y, width = it.width, height = it.height))
        // A photograph that holds the whole band (a full-bleed backdrop) is the ground the words already stand on: it is crossed only where its edge lies in the band.
        val holds = it.x <= band.x && it.y <= band.y && it.x + it.width >= band.x + band.width && it.y + it.height >= band.y + band.height

        meets && !holds
    }

    return photograph || plannedBoxes(layout).any { band.overlaps(it) }
}

/** Remembers that the words above [follower], the stack that stands below them in its columns, end at [bottom] ([followShift]). */
internal fun LayoutBuilder.noteWordsEnd(follower: StackSpec?, bottom: Double) {
    if (follower != null)
        followed[follower.id] = bottom
}

/**
 * How far the stack [stack], whose first item is set at [top] with [gap] before it, moves up so that it stands under the words it follows:
 * [FOLLOW_GAP] of the short side (or its own gap, or [FOLLOW_GAP_FLOOR_PX], where that is more, in every build) under the last item of the words, when the photograph's window is on top of an
 * upright frame, so that the free height lies at the frame's foot, away from the window, and not between the button and the legal line. 0.0 (it
 * stays where it is) when no words lead it, it already stands that near, or the window is not on top. It never moves down and never above the
 * words it follows. In a skyscraper whose words are grouped ([groupsFollower]) it follows whatever side the window is on, unless the band it would cross holds the
 * photograph, the seam or the logo's plate ([crossesBand]), where it stays.
 */
internal fun LayoutBuilder.followShift(stack: StackSpec, layout: ClassLayout, top: Double, gap: Double): Double {
    val onTop = windowOnTop()
    val groups = groupsFollower()
    val end = followed[stack.id] ?: (if (groups) buttonAbove(stack, top) else null) ?: return 0.0

    if (!onTop && !groups)
        return 0.0

    // The follower stands the floor under the words in every build, polished or not: the finish that restores a gap is a trial that may be refused, and the build that is judged is the one drawn.
    val wanted = end + max(max(FOLLOW_GAP * frame.u, FOLLOW_GAP_FLOOR_PX), gap)

    if (wanted >= top)
        return 0.0

    return if (!onTop && crossesBand(stack, layout, wanted, top)) 0.0 else wanted - top
}
