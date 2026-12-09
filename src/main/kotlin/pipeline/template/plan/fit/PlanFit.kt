package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.EDGE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import java.awt.geom.Point2D
import kotlin.math.roundToLong

// Zoom and focus are arithmetic, so the studio sets them: for every shape whose window shows a pack shot's product, the
// pair that draws the product largest while the whole of it is in view, inside the window's mask and clear of the
// window's edges. The model chooses the window; this chooses how the photograph sits in it. It reads the window through
// the same functions the picture rules use (HeroWindow and measureHero in HeroWindow.kt), so what it calls whole,
// clear and large is what the rules will measure.

/**
 * The gap the fit leaves between the product and every window edge that lies inside the artboard, as a share of the
 * window's width or height.
 */
const val PICTURE_FIT_MARGIN = 0.07

/** What the request says once for each pack shot: the studio fits the photograph, so the model chooses the window. */
const val FIT_SENTENCE =
    "The studio sets zoom and focus itself so the whole product shows as large as the window allows: " +
        "choose the window; a window smaller than this is refused."

internal const val FIT_ZOOM_STEP = 5

/** Shares and sizes are compared to this much, which is far below any share a picture can make visible. */
internal const val EPSILON = 1e-9

/**
 * The crop a window gets from a [focus] word and a [zoom] percent: what the compiler writes into the hero of the
 * template (PlanCompiler.kt), as PlanFitTest checks.
 */
internal fun cropOf(focus: PictureFocus, zoom: Int): Crop = when (focus) {
    PictureFocus.CENTER -> Crop(focusX = 0.5, focusY = 0.5, zoom = zoom / 100.0)
    PictureFocus.TOP -> Crop(focusX = 0.5, focusY = 0.3, zoom = zoom / 100.0)
    PictureFocus.BOTTOM -> Crop(focusX = 0.5, focusY = 0.7, zoom = zoom / 100.0)
    PictureFocus.LEFT -> Crop(focusX = 0.3, focusY = 0.5, zoom = zoom / 100.0)
    PictureFocus.RIGHT -> Crop(focusX = 0.7, focusY = 0.5, zoom = zoom / 100.0)
}

/**
 * The pair `fit` chose: [size] is the least, over the windows and pictures it was asked about, of the share of the
 * artboard the product is drawn at.
 */
internal class FitChoice(
    val focus: PictureFocus,
    val zoom: Int,
    val size: Double
)

private class Placed(
    val window: HeroWindow,
    val picture: LabeledFacts,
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
 * of sizes at the floor or more, and only when some window has a layer over its picture.
 */
internal fun bestFit(
    windows: List<HeroWindow>,
    pictures: List<LabeledFacts>,
    own: FocusZoom?,
    floor: Double,
    allowed: (PictureFocus, Int) -> Boolean = { _, _ -> true }
): FitChoice? {
    if (windows.isEmpty() || pictures.isEmpty())
        return null

    val grid = PictureFocus.entries.flatMap { focus ->
        (MIN_ZOOM..MAX_ZOOM step FIT_ZOOM_STEP).map { FocusZoom(focus, it) }
    }
    val trials = (listOfNotNull(own) + grid)
        .distinct()
        .map { (focus, zoom) ->
            val crop = cropOf(focus, zoom)
            val isOwn = FocusZoom(focus, zoom) == own
            val placed = windows.flatMap { window ->
                pictures.map { picture ->
                    val measure = measureHero(
                        heroWindow = window,
                        picture = picture,
                        crop = crop,
                        alone = true,
                        sampled = false
                    )
                    Placed(window, picture, measure)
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
            coversTooMuch(windows = windows, pictures = pictures, focus = trial.focus, zoom = trial.zoom)
        }
    }
    val clear = if (windows.any { it.over.isNotEmpty() }) choice(clearOfPanels) else null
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
        crop = cropOf(trial.focus, trial.zoom),
        alone = true
    ).masked <= 0.0
}

/**
 * True when a shape or a layer drawn over the picture covers more of any pack shot's product in one of [windows] than
 * the rules allow, with the crop of [focus] and [zoom].
 */
private fun coversTooMuch(
    windows: List<HeroWindow>,
    pictures: List<LabeledFacts>,
    focus: PictureFocus,
    zoom: Int
): Boolean {
    val crop = cropOf(focus, zoom)

    return windows.any { window ->
        pictures.any { picture ->
            val measure = measureHero(heroWindow = window, picture = picture, crop = crop, alone = true)
            measure.covered > PICTURE_MAX_COVERED
        }
    }
}

/**
 * What [fitPlan] made of an answer: the plan that is proved, stored and shown ([accepted]), and the [shapes] whose zoom
 * or focus the studio changed.
 */
class FittedPlan(
    val accepted: AcceptedPlan,
    val shapes: List<AspectClass>
)

/**
 * Sets zoom and focus of every shape of [accepted] whose window shows a pack shot of [pictures] to the pair [bestFit]
 * finds for it, and compiles the plan again under the template's own id. A shape whose answer already has the pair, or
 * has no picture, or for which no pair keeps the product whole, is left as it is; so is a shape where the fitted pair
 * makes a shape or layer drawn over the picture cover more of the product than the rules allow and the answer's own
 * pair did not. With no pack shot among [pictures] but a scene whose product was located, the shapes are fitted by
 * [sceneFit] instead (the zoom is never raised); with neither nothing is changed. A campaign with both is fitted for
 * its pack shots, among the pairs that also keep the located product of every scene whole, inside the mask and
 * uncovered (the test [sceneFit] uses); a shape for which no such pair exists is left as the answer wrote it. The
 * answer's text is never changed: only the plan the studio proves and stores.
 */
fun fitPlan(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): FittedPlan {
    val packShots = pictures.filter { it.facts.measured }
    val located = pictures.filter { it.facts.located }
    val scenes = if (packShots.isEmpty()) located else emptyList()

    if (packShots.isEmpty() && scenes.isEmpty())
        return FittedPlan(accepted = accepted, shapes = emptyList())

    val padded = paddedScenes(located)
    val changes = mutableMapOf<AspectClass, Picture>()

    for (shape in planShapes) {
        val picture = accepted.plan.layouts[shape]?.picture ?: continue
        val windows = heroWindowsOf(
            template = accepted.template,
            shape = shape,
            formats = formats,
            content = content,
            tokens = tokens,
            fonts = fonts,
            pictures = pictures
        )
        val own = FocusZoom(picture.focus, picture.zoom)

        if (scenes.isNotEmpty()) {
            val chosen = sceneFit(windows, scenes, own) ?: continue

            if (chosen != own)
                changes[shape] = picture.copy(focus = chosen.focus, zoom = chosen.zoom)

            continue
        }

        // A located scene is drawn in the same window with the same crop: only a pair that keeps its product whole and
        // uncovered is a candidate.
        val floor = sizeFloor(shape)

        val fit = if (located.isEmpty()) {
            bestFit(windows = windows, pictures = packShots, own = own, floor = floor)
        } else {
            bestFit(windows = windows, pictures = packShots, own = own, floor = floor) { focus, zoom ->
                sceneProductShown(windows = windows, scenes = located, padded = padded, focus = focus, zoom = zoom)
            }
        }

        val best = fit ?: continue

        if (best.focus == picture.focus && best.zoom == picture.zoom)
            continue

        val covers = { focus: PictureFocus, zoom: Int ->
            coversTooMuch(windows = windows, pictures = packShots, focus = focus, zoom = zoom)
        }

        if (covers(best.focus, best.zoom) && !covers(picture.focus, picture.zoom))
            continue

        changes[shape] = picture.copy(focus = best.focus, zoom = best.zoom)
    }

    if (changes.isEmpty())
        return FittedPlan(accepted = accepted, shapes = emptyList())

    val plan = accepted.plan.withPictures(changes)

    return when (val compiled = compilePlan(plan, accepted.template.id)) {
        is PlanResult.Ok -> FittedPlan(AcceptedPlan(plan, compiled.value), changes.keys.toList())
        is PlanResult.Refused -> FittedPlan(accepted = accepted, shapes = emptyList())
    }
}

internal fun LayoutPlan.withPictures(changes: Map<AspectClass, Picture>): LayoutPlan {
    fun ShapeLayout.at(shape: AspectClass): ShapeLayout = changes[shape]?.let { copy(picture = it) } ?: this

    return copy(
        layouts = layouts.copy(
            skyscraper = layouts.skyscraper.at(AspectClass.SKYSCRAPER),
            tall = layouts.tall.at(AspectClass.TALL),
            portrait = layouts.portrait.at(AspectClass.PORTRAIT),
            square = layouts.square.at(AspectClass.SQUARE),
            landscape = layouts.landscape.at(AspectClass.LANDSCAPE)
        )
    )
}

/**
 * The sentence that says what the studio does with zoom and focus of a pack shot; null for a scene, whose zoom and
 * focus are the model's.
 */
fun fitSentence(facts: PictureFacts): String? = if (facts.measured) FIT_SENTENCE else null
