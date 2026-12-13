package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.artboardOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import kotlin.math.abs

/** The least share of the headline's box, from 0 to 1, that must lie on the photograph for the headline to count as on it: a quarter, so that a corner touching the photograph does not. */
const val HEADLINE_ON_PHOTOGRAPH = 0.25

/** More than this part of the words' block, from 0 to 1, lying on the photograph means the photograph is behind the words and not beside them: half. */
const val WORDS_BEHIND_PHOTOGRAPH = 0.5

/** The angle, in degrees, from which a headline counts as turned: two. It is kept for the request's wording and does not make one arrangement differ from another. */
const val HEADLINE_TURNED_FROM = 2.0

/** The slots of the words a person reads as one block: the eyebrow, the headline, the subheadline and the button. The logo is left out. */
private val wordsSlots = setOf("eyebrow", "headline", "subheadline", "cta")

/**
 * How one design is arranged at one size, as a person sees it. [edge] is where the photograph stands from the words, [share] is how much of the frame
 * the seen photograph takes (0 to 1), and [wordsX] and [wordsY] are where the middle of the words' block stands, as fractions of the frame's width
 * and height. [overPhoto] is true when the headline lies on the photograph, and [turned] when the headline is set at an angle.
 * Color, type face, alignment, riders, the badge and the shape of a seam are not part of it.
 */
data class SizePrint(
    val edge: PhotoEdge,
    val share: Double,
    val wordsX: Double,
    val wordsY: Double,
    val overPhoto: Boolean,
    val turned: Boolean
)

/**
 * The print of a built [document]: where its photograph is seen ([seenPhotographOf]), how much of the frame it takes, where the words stand
 * (the eyebrow, the headline, the subheadline and the button, whatever of them the size has), whether the headline lies on the photograph and whether it is turned.
 * A document with no words puts their middle at the middle of the frame. It builds nothing and draws nothing: it reads the layers' boxes.
 */
fun sizePrintOf(document: CreativeDocument): SizePrint {
    val frame = artboardOf(document)
    val seen = seenPhotographOf(document)
    val words = document.layers.filter { it.visible && it.slot in wordsSlots && (it is Layer.Text || it is Layer.Cta) }
    val block = words.map { boxOf(it) }.takeIf { it.isNotEmpty() }?.let(::union)
    val headline = words.firstOrNull { it.slot == "headline" }
    val centerX = block?.let { (it.x + it.width / 2) / frame.width } ?: 0.5
    val centerY = block?.let { (it.y + it.height / 2) / frame.height } ?: 0.5

    return SizePrint(
        edge = edgeOf(seen, block, frame),
        share = seen.share,
        wordsX = centerX,
        wordsY = centerY,
        overPhoto = headline != null && seen.partUnder(boxOf(headline)) > HEADLINE_ON_PHOTOGRAPH,
        turned = headline != null && abs(headline.rotation) >= HEADLINE_TURNED_FROM
    )
}

/** The side [seen] stands on from the words' [block]: behind them when most of the block lies on it, else the side the larger offset of the two centers, as fractions of the [frame], points to. */
private fun edgeOf(seen: SeenPhotograph, block: Box?, frame: Box): PhotoEdge {
    val photograph = seen.box ?: return PhotoEdge.NONE

    if (block != null && seen.partUnder(block) > WORDS_BEHIND_PHOTOGRAPH)
        return PhotoEdge.BEHIND

    val toward = block ?: frame
    val across = ((photograph.x + photograph.width / 2) - (toward.x + toward.width / 2)) / frame.width
    val down = ((photograph.y + photograph.height / 2) - (toward.y + toward.height / 2)) / frame.height

    return when {
        abs(across) >= abs(down) && across < 0 -> PhotoEdge.START
        abs(across) >= abs(down) -> PhotoEdge.END
        down < 0 -> PhotoEdge.TOP
        else -> PhotoEdge.BOTTOM
    }
}

/** The smallest box that holds every one of [boxes], which is not empty. */
private fun union(boxes: List<Box>): Box {
    val left = boxes.minOf { it.x }
    val top = boxes.minOf { it.y }

    return Box(left, top, boxes.maxOf { it.x + it.width } - left, boxes.maxOf { it.y + it.height } - top)
}
