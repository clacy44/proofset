package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.Template
import kotlin.math.abs
import kotlin.math.max

/** px: how far from the frame's top, left and right edges a window's edges may lie and still count as standing at them. */
private const val TALL_EDGE_SLACK_PX = 1.0

/** px: how far a panel's foot may lie from the window's foot and still count as standing on it. */
private const val FOOT_SLACK_PX = 1.0

/**
 * Whether [format] is drawn from a skyscraper layout that a directed plan wrote, with a photograph that can be given the room under it: a window that runs the frame's whole width from
 * its top edge and stops short of its foot ([ownWindowFoot]). The words of such a column stand in the middle of the rows under the window, so the ground between the window's foot and the
 * first line is bare; the finished build may draw the window down to that line ([windowFootDecided]).
 */
internal fun Template.writesTallRoom(format: Format): Boolean {
    val shape = aspectClassOf(format.width, format.height)
    val layout = layouts[shape]

    return directed && shape == AspectClass.SKYSCRAPER && layout != null && layout.bannerPicture == null && layout.ownWindowFoot(frameOf(format)) != null
}

/** The gap, in px, that the photograph's foot keeps from the first line of words: the gap the words keep from a logo's plate, the larger of [LOGO_GAP] of the short side and [LOGO_WORDS_GAP_FLOOR_PX]. */
internal fun tallWindowGap(frame: Frame): Double = max(LOGO_GAP * frame.u, LOGO_WORDS_GAP_FLOOR_PX)

/**
 * The y, in px, of the foot of this layout's photograph window when the plan wrote it for a skyscraper and it can be drawn further down: it runs from the frame's left to its right
 * edge, starts at the top, has no mask and no aspect, and stops short of the frame's foot. Null for any other window.
 */
internal fun ClassLayout.ownWindowFoot(frame: Frame): Double? {
    val spec = hero ?: return null

    if (spec.mask != null || spec.box.aspect != null)
        return null

    val window = frame.box(spec.box)
    val atTop = window.y <= TALL_EDGE_SLACK_PX
    val across = window.x <= TALL_EDGE_SLACK_PX && window.x + window.width >= frame.width - TALL_EDGE_SLACK_PX
    val foot = window.y + window.height

    return foot.takeIf { atTop && across && it < frame.height - TALL_EDGE_SLACK_PX }
}

/**
 * This skyscraper layout with its photograph's window drawn down to [foot] px: the window keeps its width and its top and takes the new height, and each panel that stands on the window's
 * foot (a fade over the picture) moves down with it by the same distance, keeping its height. The words stay where they are. Null when the window cannot be drawn there ([ownWindowFoot]), [foot]
 * is not under the window's own, or a shape other than such a panel lies across the ground the window takes, so that the engine keeps the layout as it is.
 */
internal fun ClassLayout.withWindowFoot(foot: Double, frame: Frame): ClassLayout? {
    val picture = hero ?: return null
    val was = ownWindowFoot(frame) ?: return null

    if (foot <= was + FOOT_SLACK_PX || foot > frame.height)
        return null

    val window = frame.box(picture.box)
    val shift = foot - was
    val moved = shapes.map { shape ->
        val box = frame.box(shape.box)
        val standsOnFoot = shape.aboveHero && abs(box.y + box.height - was) <= FOOT_SLACK_PX && box.y >= window.y - FOOT_SLACK_PX
        val crosses = box.y + box.height > was + FOOT_SLACK_PX && box.y < foot

        when {
            standsOnFoot -> shape.copy(box = specOf(box.copy(y = box.y + shift), shape.box))
            crosses -> return null
            else -> shape
        }
    }
    val spec = BoxSpec(x = picture.box.x, y = picture.box.y, w = picture.box.w, h = pxOf(foot - window.y), anchor = picture.box.anchor)

    return copy(hero = picture.copy(box = spec), shapes = moved)
}

/** The feet, in px, to try for a window whose own foot is [own] where the first line of words lets it reach [widest]: [widest], then two thirds and one third of the way to it from [own]; none that is not under [own]. */
internal fun windowFeet(own: Double, widest: Double): List<Double> =
    listOf(1.0, 2.0 / 3.0, 1.0 / 3.0).map { own + (widest - own) * it }.filter { it > own + FOOT_SLACK_PX }

/** The y, in px, of the foot of the photograph layer of this document, or null where it has none. */
internal fun CreativeDocument.photographFoot(): Double? =
    layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" || it.slot == "backdrop" }?.let { it.y + it.height }

/** The y, in px, of the top of the highest line of words or button of this document, or null where it has none. */
internal fun CreativeDocument.firstWordTop(): Double? =
    layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot != null && it.visible }.minOfOrNull { it.y }
