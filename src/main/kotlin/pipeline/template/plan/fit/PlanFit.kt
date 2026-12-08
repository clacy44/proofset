package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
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
// the same functions the picture rules use (HeroWindow and measureHero in PlanPicture.kt), so what it calls whole,
// clear and large is what the rules will measure.

/**
 * The gap the fit leaves between the product and every window edge that lies inside the artboard, as a share of the
 * window's width or height.
 */
const val PICTURE_FIT_MARGIN = 0.07

/** What the request says once for each pack shot: the studio fits the photograph, so the model chooses the window. */
const val FIT_SENTENCE = "The studio sets zoom and focus itself so the whole product shows as large as the window allows: choose the window; a window smaller than this is refused."

internal const val FIT_ZOOM_STEP = 5

/** Shares and sizes are compared to this much, which is far below any share a picture can make visible. */
internal const val EPSILON = 1e-9

/**
 * The crop a window gets from a [focus] word and a [zoom] percent: what the compiler writes into the hero of the
 * template (PlanCompiler.kt), as PlanFitTest checks.
 */
internal fun cropOf(focus: PictureFocus, zoom: Int): Crop = when (focus) {
    PictureFocus.CENTER -> Crop(0.5, 0.5, zoom / 100.0)
    PictureFocus.TOP -> Crop(0.5, 0.3, zoom / 100.0)
    PictureFocus.BOTTOM -> Crop(0.5, 0.7, zoom / 100.0)
    PictureFocus.LEFT -> Crop(0.3, 0.5, zoom / 100.0)
    PictureFocus.RIGHT -> Crop(0.7, 0.5, zoom / 100.0)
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
    own: Pair<PictureFocus, Int>?,
    floor: Double,
    allowed: (PictureFocus, Int) -> Boolean = { _, _ -> true }
): FitChoice? {
    if (windows.isEmpty() || pictures.isEmpty()) return null
    val grid = PictureFocus.entries.flatMap { focus -> (MIN_ZOOM..MAX_ZOOM step FIT_ZOOM_STEP).map { focus to it } }
    val trials = (listOfNotNull(own) + grid).distinct().map { (focus, zoom) ->
        val crop = cropOf(focus, zoom)
        Trial(focus, zoom, (focus to zoom) == own, windows.flatMap { w -> pictures.map { p -> Placed(w, p, measureHero(w, p, crop, alone = true, sampled = false)) } })
    }.filter { trial -> trial.placed.all { it.measure.cut <= EPSILON } }.filter { allowed(it.focus, it.zoom) }
    fun winner(margin: Double, accepts: (Trial) -> Boolean): Trial? = trials.filter { trial -> trial.placed.all { (it.measure.margin ?: 1.0) >= margin - EPSILON } }
        .sortedWith(compareBy({ -(it.size * 1e9).roundToLong() }, { if (it.own) 0 else 1 }, { it.zoom }, { it.focus.ordinal }))
        .firstOrNull { insideMasks(it, clear = margin) && accepts(it) }
    fun choice(accepts: (Trial) -> Boolean): Trial? {
        val clear = winner(PICTURE_FIT_MARGIN, accepts)
        return if (clear != null && clear.size >= floor - EPSILON) clear else winner(PICTURE_MIN_MARGIN, accepts) ?: clear
    }
    val covered = mutableMapOf<Trial, Boolean>()
    val clearOfPanels = { trial: Trial -> trial.size >= floor - EPSILON && !covered.getOrPut(trial) { coversTooMuch(windows, pictures, trial.focus, trial.zoom) } }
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
    val d = placed.measure.drawn
    val w = placed.window.window
    val board = placed.window.artboard
    val grows = clear >= PICTURE_FIT_MARGIN - EPSILON
    val left = if (grows && w.x > board.x + EDGE_TOLERANCE) PICTURE_FIT_MARGIN * w.width else 0.0
    val right = if (grows && w.x + w.width < board.x + board.width - EDGE_TOLERANCE) PICTURE_FIT_MARGIN * w.width else 0.0
    val top = if (grows && w.y > board.y + EDGE_TOLERANCE) PICTURE_FIT_MARGIN * w.height else 0.0
    val bottom = if (grows && w.y + w.height < board.y + board.height - EDGE_TOLERANCE) PICTURE_FIT_MARGIN * w.height else 0.0
    val corners = listOf(
        Point2D.Double(d.x, d.y),
        Point2D.Double(d.x + d.width, d.y),
        Point2D.Double(d.x, d.y + d.height),
        Point2D.Double(d.x + d.width, d.y + d.height)
    )
    val grown = listOf(
        Point2D.Double(d.x - left, d.y - top),
        Point2D.Double(d.x + d.width + right, d.y - top),
        Point2D.Double(d.x - left, d.y + d.height + bottom),
        Point2D.Double(d.x + d.width + right, d.y + d.height + bottom)
    )
    (corners + grown).all { mask.contains(it) } && measureHero(placed.window, placed.picture, cropOf(trial.focus, trial.zoom), alone = true).masked <= 0.0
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
    return windows.any { w -> pictures.any { p -> measureHero(w, p, crop, alone = true).covered > PICTURE_MAX_COVERED } }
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
    if (packShots.isEmpty() && scenes.isEmpty()) return FittedPlan(accepted, emptyList())
    val padded = paddedScenes(located)
    val changes = mutableMapOf<AspectClass, Picture>()
    for (shape in planShapes) {
        val picture = accepted.plan.layouts[shape]?.picture ?: continue
        val windows = heroWindowsOf(accepted.template, shape, formats, content, tokens, fonts, pictures)
        val own = picture.focus to picture.zoom
        if (scenes.isNotEmpty()) {
            val chosen = sceneFit(windows, scenes, own) ?: continue
            if (chosen != own) changes[shape] = picture.copy(focus = chosen.first, zoom = chosen.second)
            continue
        }
        // A located scene is drawn in the same window with the same crop: only a pair that keeps its product whole and
        // uncovered is a candidate.
        val best = (
            if (located.isEmpty()) bestFit(windows, packShots, own, sizeFloor(shape))
            else bestFit(windows, packShots, own, sizeFloor(shape)) { focus, zoom -> sceneProductShown(windows, located, padded, focus, zoom) }
        ) ?: continue
        if (best.focus == picture.focus && best.zoom == picture.zoom) continue
        if (coversTooMuch(windows, packShots, best.focus, best.zoom) && !coversTooMuch(windows, packShots, picture.focus, picture.zoom)) continue
        changes[shape] = picture.copy(focus = best.focus, zoom = best.zoom)
    }
    if (changes.isEmpty()) return FittedPlan(accepted, emptyList())
    val plan = accepted.plan.withPictures(changes)
    return when (val compiled = compilePlan(plan, accepted.template.id)) {
        is PlanOk -> FittedPlan(AcceptedPlan(plan, compiled.value), changes.keys.toList())
        is PlanRefused -> FittedPlan(accepted, emptyList())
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
