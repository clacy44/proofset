package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.EDGE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import java.awt.geom.Point2D
import kotlin.math.roundToLong

/**
 * The gap the fit leaves between the product and every window edge that lies inside the artboard, as a share of the
 * window's width or height.
 */
const val PICTURE_FIT_MARGIN = 0.07


internal const val FIT_ZOOM_STEP = 5

/** Shares and sizes are compared to this much, which is far below any share a picture can make visible. */
internal const val EPSILON = 1e-9


private class Placed(
    val window: HeroWindow,
    val picture: LabeledFacts,
    val crop: Crop,
    val measure: HeroMeasure
)


private class Trial(
    val focus: PictureFocus,
    val zoom: Int,
    val own: Boolean,
    val placed: List<Placed>
) {

    val size: Double = placed.minOf { it.measure.size }
}


/**
 * The zoom (from [MIN_ZOOM] to [MAX_ZOOM] in steps of 5) and focus that draw the product of every picture in [pictures]
 * largest in every one of [windows] at once, while the whole product is in view, its four corners are inside the
 * window's mask, and at least [PICTURE_FIT_MARGIN] of the window's side is clear on every edge that lies inside the
 * artboard (and, for a window with a mask, the corners of the product grown by that much are inside the mask too,
 * [insideMasks]); but that pair is taken only when it draws the product at [floor] or more. Otherwise, and when no pair
 * leaves that much, the largest with at least [PICTURE_MIN_MARGIN] clear is taken (it is never smaller than the first,
 * so the fit never draws the product smaller than a pair that leaves 7 percent clear). [own] is the pair the answer
 * wrote: it competes with the rest in both tiers, and wins a tie. A tie after that goes to the lower zoom and then to
 * the focus word that comes first. Null when no pair keeps the product whole. Only a pair that [allowed] says yes to is
 * considered.
 *
 * Among those, the choice is first made over the pairs that draw the product at [floor] or more and for which no shape
 * or layer drawn over the picture covers more of the product than the rules allow in any window ([coversTooMuch]); when
 * there is none, the choice over every pair is taken. A pair is tested for the cover only when it comes up in the order
 * of sizes at the floor or more, and only when some window has a layer or a line over its picture. A line that crosses the
 * product counts as covering it. Every pair is measured with the crop the builder draws for it ([drawnAt]), so a window
 * whose single photograph is fitted clear of a seam is measured as drawn.
 */
internal fun bestFit(
    windows: List<HeroWindow>,
    pictures: List<LabeledFacts>,
    own: FocusZoom?,
    floor: Double,
    allowed: (PictureFocus, Int) -> Boolean = { _, _ -> true }
): FitChoice? {
    val judged = windows.filter { window -> pictures.any { window.judges(it) } }

    if (judged.isEmpty() || pictures.isEmpty())
        return null

    val grid = PictureFocus.entries.flatMap { focus ->
        (MIN_ZOOM..MAX_ZOOM step FIT_ZOOM_STEP).map { FocusZoom(focus, it) }
    }
    val trials = (listOfNotNull(own) + grid)
        .distinct()
        .map { (focus, zoom) ->
            val isOwn = FocusZoom(focus, zoom) == own
            val placed = judged.flatMap { window ->
                val crop = window.drawnAt(focus, zoom)

                pictures.filter { window.judges(it) }.map { picture ->
                    val measure = measureHero(
                        heroWindow = window,
                        picture = picture,
                        crop = crop,
                        alone = true,
                        sampled = false
                    )
                    Placed(window, picture, crop, measure)
                }
            }

            Trial(focus = focus, zoom = zoom, own = isOwn, placed = placed)
        }
        .filter { trial -> trial.placed.all { it.measure.cut <= EPSILON } }
        .filter { allowed(it.focus, it.zoom) }

    fun winner(margin: Double, accepts: (Trial) -> Boolean): Trial? {
        val clearEnough = trials.filter { trial -> trial.placed.all { (it.measure.margin ?: 1.0) >= margin - EPSILON } }
        val largestSize = { trial: Trial -> -(trial.size * 1e9).roundToLong() }
        val ownFirst = { trial: Trial -> if (trial.own) 0 else 1 }
        val lowerZoom = { trial: Trial -> trial.zoom }
        val focusOrder = { trial: Trial -> trial.focus.ordinal }

        return clearEnough
            .sortedWith(compareBy(largestSize, ownFirst, lowerZoom, focusOrder))
            .firstOrNull { insideMasks(it, clear = margin) && accepts(it) }
    }

    fun choice(accepts: (Trial) -> Boolean): Trial? {
        val clear = winner(PICTURE_FIT_MARGIN, accepts)
        val largeEnough = clear != null && clear.size >= floor - EPSILON
        return if (largeEnough) clear else winner(PICTURE_MIN_MARGIN, accepts) ?: clear
    }

    val covered = mutableMapOf<Trial, Boolean>()
    val clearOfPanels = { trial: Trial ->
        val largeEnough = trial.size >= floor - EPSILON
        largeEnough && !covered.getOrPut(trial) {
            coversTooMuch(windows = judged, pictures = pictures, focus = trial.focus, zoom = trial.zoom)
        }
    }
    val clear = if (judged.any { it.over.isNotEmpty() || it.lines.isNotEmpty() }) choice(clearOfPanels) else null
    val chosen = clear ?: choice { true }

    return chosen?.let { FitChoice(it.focus, it.zoom, it.size) }
}


/**
 * True when the product lies inside every window's mask: its four corners are (the masks are convex), and then the
 * points sampled over it, as the rules sample them. For the tier of [PICTURE_FIT_MARGIN] the corners of the product
 * grown by [PICTURE_FIT_MARGIN] of the window's width and height are inside the mask as well, so that the clear space
 * is measured to the mask's outline at the corners and not only to the window's box. A side of the window that lies on
 * the artboard's edge is not grown (no gap is asked of it, as in [measureHero]).
 */
private fun insideMasks(trial: Trial, clear: Double): Boolean = trial.placed.all { placed ->
    val mask = placed.window.mask ?: return@all true

    val drawn = placed.measure.drawn
    val window = placed.window.window
    val board = placed.window.artboard
    val grows = clear >= PICTURE_FIT_MARGIN - EPSILON
    val growsLeft = grows && window.x > board.x + EDGE_TOLERANCE
    val growsRight = grows && window.x + window.width < board.x + board.width - EDGE_TOLERANCE
    val growsTop = grows && window.y > board.y + EDGE_TOLERANCE
    val growsBottom = grows && window.y + window.height < board.y + board.height - EDGE_TOLERANCE
    val left = if (growsLeft) PICTURE_FIT_MARGIN * window.width else 0.0
    val right = if (growsRight) PICTURE_FIT_MARGIN * window.width else 0.0
    val top = if (growsTop) PICTURE_FIT_MARGIN * window.height else 0.0
    val bottom = if (growsBottom) PICTURE_FIT_MARGIN * window.height else 0.0

    val corners = listOf(
        Point2D.Double(drawn.x, drawn.y),
        Point2D.Double(drawn.x + drawn.width, drawn.y),
        Point2D.Double(drawn.x, drawn.y + drawn.height),
        Point2D.Double(drawn.x + drawn.width, drawn.y + drawn.height)
    )
    val grown = listOf(
        Point2D.Double(drawn.x - left, drawn.y - top),
        Point2D.Double(drawn.x + drawn.width + right, drawn.y - top),
        Point2D.Double(drawn.x - left, drawn.y + drawn.height + bottom),
        Point2D.Double(drawn.x + drawn.width + right, drawn.y + drawn.height + bottom)
    )
    val cornersInside = (corners + grown).all { mask.contains(it) }

    cornersInside && measureHero(
        heroWindow = placed.window,
        picture = placed.picture,
        crop = placed.crop,
        alone = true
    ).masked <= 0.0
}


/**
 * True when a shape or a layer drawn over the picture covers more of any pack shot's product in one of [windows] than
 * the rules allow, or a line drawn over it crosses the product ([measureHero] with lines, as the rules find it), with the
 * crop the builder draws for [focus] and [zoom].
 */
internal fun coversTooMuch(
    windows: List<HeroWindow>,
    pictures: List<LabeledFacts>,
    focus: PictureFocus,
    zoom: Int
): Boolean {
    return windows.any { window ->
        val crop = window.drawnAt(focus, zoom)

        pictures.filter { window.judges(it) }.any { picture ->
            val measure = measureHero(heroWindow = window, picture = picture, crop = crop, alone = true, lines = true)
            measure.covered > PICTURE_MAX_COVERED || measure.crossedBy != null
        }
    }
}
