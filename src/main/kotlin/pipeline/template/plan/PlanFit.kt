package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layoutFormatOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.BrandTokens
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.shapePath
import io.github.clacy44.creative.pipeline.template.CreativeContent
import java.awt.geom.Point2D
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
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

private const val FIT_ZOOM_STEP = 5

/** Shares and sizes are compared to this much, which is far below any share a picture can make visible. */
private const val EPSILON = 1e-9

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
 * The pair [fit] chose: [size] is the least, over the windows and pictures it was asked about, of the share of the
 * artboard the product is drawn at.
 */
internal class FitChoice(
    val focus: PictureFocus,
    val zoom: Int,
    val size: Double
)

private class Placed(
    val window: HeroWindow,
    val picture: LabelledFacts,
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
    pictures: List<LabelledFacts>,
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
        .sortedWith(compareBy<Trial>({ -(it.size * 1e9).roundToLong() }, { if (it.own) 0 else 1 }, { it.zoom }, { it.focus.ordinal }))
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
    pictures: List<LabelledFacts>,
    focus: PictureFocus,
    zoom: Int
): Boolean {
    val crop = cropOf(focus, zoom)
    return windows.any { w -> pictures.any { p -> measureHero(w, p, crop, alone = true).covered > PICTURE_MAX_COVERED } }
}

/**
 * The share of a located box's width and height that the scene fit adds on every side before it asks whether the box is
 * in view: a located box is approximate.
 */
const val SCENE_BOX_MARGIN = 0.03

/** [facts]' subject with [SCENE_BOX_MARGIN] of its width and height added on every side, kept inside the photograph. */
private fun paddedFacts(facts: PictureFacts): PictureFacts {
    val box = checkNotNull(facts.subject)
    val x0 = max(0.0, box.x - SCENE_BOX_MARGIN * box.w)
    val y0 = max(0.0, box.y - SCENE_BOX_MARGIN * box.h)
    val x1 = min(1.0, box.x + box.w + SCENE_BOX_MARGIN * box.w)
    val y1 = min(1.0, box.y + box.h + SCENE_BOX_MARGIN * box.h)
    return facts.copy(subject = Frac(x0, y0, x1 - x0, y1 - y0))
}

/**
 * [scenes] with each located subject padded by [SCENE_BOX_MARGIN], as [sceneFit] and [bestFit] ask whether it is in
 * view.
 */
private fun paddedScenes(scenes: List<LabelledFacts>): List<LabelledFacts> = scenes.map { LabelledFacts(it.label, it.asset, paddedFacts(it.facts)) }

/**
 * Every focus word, [own] first and then nearest first by the distance between the crops they make, and in the order of
 * the list when two are as near.
 */
private fun nearestFocuses(own: PictureFocus): List<PictureFocus> {
    val at = cropOf(own, MIN_ZOOM)
    fun distance(focus: PictureFocus) = cropOf(focus, MIN_ZOOM).let { hypot(it.focusX - at.focusX, it.focusY - at.focusY) }
    return PictureFocus.entries.sortedWith(compareBy<PictureFocus>({ distance(it) }, { it.ordinal }))
}

/**
 * True when, with the crop of [focus] and [zoom], the located product of every one of [scenes] is whole, inside the
 * mask and uncovered in every one of [windows].
 */
private fun sceneProductShown(
    windows: List<HeroWindow>,
    scenes: List<LabelledFacts>,
    padded: List<LabelledFacts>,
    focus: PictureFocus,
    zoom: Int
): Boolean {
    val crop = cropOf(focus, zoom)
    return windows.all { w ->
        scenes.indices.all { i ->
            measureHero(w, padded[i], crop, alone = true, sampled = false).cut <= EPSILON &&
                measureHero(w, scenes[i], crop, alone = true).let { it.masked <= 0.0 && it.covered <= PICTURE_MAX_COVERED }
        }
    }
}

/**
 * The pair for a scene's window: a scene is worth its surroundings, so the zoom is never raised. The answer's own pair
 * is kept when the located product of every one of [scenes] is whole (with [SCENE_BOX_MARGIN] added on every side of
 * its box), inside every window's mask and uncovered there. Otherwise the first pair that does, trying the answer's own
 * zoom and then each lower zoom in steps of 5 down to [MIN_ZOOM], each with every focus word, the one nearest the
 * answer's own first. Null when no pair does: the answer's own stays, and the rules report what they find.
 */
internal fun sceneFit(
    windows: List<HeroWindow>,
    scenes: List<LabelledFacts>,
    own: Pair<PictureFocus, Int>
): Pair<PictureFocus, Int>? {
    if (windows.isEmpty() || scenes.isEmpty()) return null
    val padded = paddedScenes(scenes)
    val lower = generateSequence(own.second - (if (own.second % FIT_ZOOM_STEP == 0) FIT_ZOOM_STEP else own.second % FIT_ZOOM_STEP)) { it - FIT_ZOOM_STEP }.takeWhile { it >= MIN_ZOOM }
    val zooms = listOf(own.second) + lower
    val focuses = nearestFocuses(own.first)
    return zooms.firstNotNullOfOrNull { zoom -> focuses.firstOrNull { focus -> sceneProductShown(windows, scenes, padded, focus, zoom) }?.let { it to zoom } }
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
    pictures: List<LabelledFacts>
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

/** The window masks the smallest window is worked out for, with the words a sentence calls them by. */
private enum class Frame(
    val phrase: String,
    val mask: PictureMask
) {
    NONE("no mask", PictureMask.NONE),
    ARCH("an arch", PictureMask.ARCH),
    OVAL("an oval", PictureMask.ELLIPSE),
    CIRCLE("a circle", PictureMask.CIRCLE),
}

/**
 * A window of [cols] by [rows] cells in the middle of the artboard of every size in [formats] that has [shape], in the
 * form the fit reads, with the outline of [frame]: the cells are twelfths of each size's own width and height, so a
 * narrow size of the shape gets a narrow window, as the compiler lays it.
 */
private fun cellWindows(
    formats: List<Format>,
    shape: AspectClass,
    cols: Int,
    rows: Int,
    frame: Frame
): List<HeroWindow> =
    formats.filter { layoutClassOf(it) == shape }.map { format ->
        // The cells are twelfths of the size the layout is built at: the whole size, or the virtual frame of one with a
        // safe area of its own, set below the band the apps cover.
        val built = layoutFormatOf(format)
        val width = built.width.toDouble()
        val height = built.height.toDouble()
        // The measures read the window against the part of the artboard the layout is built for, which is the virtual
        // frame for a size with a safe area of its own.
        val shiftY = (format.safeArea?.top ?: 0.0).takeIf { built !== format } ?: 0.0
        val artboard = Box(0.0, shiftY, width, height)
        val area = Box(
            (GRID - cols) / 2.0 * width / GRID,
            shiftY + (GRID - rows) / 2.0 * height / GRID,
            cols * width / GRID,
            rows * height / GRID
        )
        // A circle window is the largest square that fits in its area, in the middle of it, as the compiler lays it
        // (PlanCompiler.kt).
        val side = min(area.width, area.height)
        val window = if (frame == Frame.CIRCLE) Box(area.x + (area.width - side) / 2, area.y + (area.height - side) / 2, side, side) else area
        val kind = when (frame) {
            Frame.NONE -> null
            Frame.ARCH -> ShapeKind.ARCH
            Frame.OVAL, Frame.CIRCLE -> ShapeKind.ELLIPSE
        }
        HeroWindow(
            shape,
            "${format.name} ${format.width}x${format.height}",
            window,
            artboard,
            kind?.let { shapePath(it, window, 0.0, emptyList()) },
            null,
            Crop(),
            emptyList()
        )
    }

/**
 * The fewest cells, and then the smallest long side and the fewest columns, of a window with the outline of [frame] in
 * [shape] that the fit draws the product of [facts] in at the size floor ([sizeFloor]) or more, in every size of
 * [formats] that has [shape] at once (as the rules judge every size, the narrowest included): as columns by rows. The
 * window is taken in the middle of each artboard, clear of its edges, as the margin rule counts every edge of a window
 * that does not lie on the artboard's. Null when no window of up to [GRID] cells each way does.
 */
private fun smallestWindow(
    facts: PictureFacts,
    shape: AspectClass,
    frame: Frame,
    formats: List<Format>
): Pair<Int, Int>? {
    val picture = listOf(LabelledFacts("the product", "", facts))
    val floor = sizeFloor(shape)
    val windows = (2..GRID).flatMap { cols -> (2..GRID).map { rows -> cols to rows } }
        .sortedWith(compareBy({ it.first * it.second }, { max(it.first, it.second) }, { it.first }))
    return windows.firstOrNull { (cols, rows) -> bestFit(
        cellWindows(formats, shape, cols, rows, frame),
        picture,
        null,
        floor
    )?.let { it.size >= floor - EPSILON } == true }
}

/**
 * One sentence for [shape]: the smallest window, in cells (width by height), that draws the pack shot's product at the
 * size floor in every size of [formats] that has [shape] once the studio has fitted zoom and focus, for each outline a
 * window may have (none, an arch, an oval, a circle), outlines with the same window together. Null for a scene and for
 * a product that no window of the shape draws at the floor.
 */
fun smallestWindowSentence(facts: PictureFacts, shape: AspectClass, formats: List<Format> = builtInFormats()): String? {
    if (!facts.measured) return null
    val found = Frame.entries.map { it to smallestWindow(facts, shape, it, formats) }
    val reached = found.mapNotNull { (frame, size) -> size?.let { frame to it } }
    if (reached.isEmpty()) return null
    val groups = reached.groupBy({ it.second }, { it.first.phrase })
    val parts = if (groups.size == 1 && reached.size == Frame.entries.size) {
        listOf("${groups.keys.single().first} by ${groups.keys.single().second} with or without a mask")
    } else {
        groups.map { (size, phrases) -> "${size.first} by ${size.second} with ${phrases.joinToString(" or ")}" }
    }
    val list = if (parts.size == 1) parts.single() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    val missing = found.filter { it.second == null }.joinToString(" or ") { it.first.phrase }
    return "${shape.word}: the smallest window that draws the product at the least size of ${percent(sizeFloor(shape))}% of the artboard is, in cells (width by height), $list" +
        (if (missing.isEmpty()) "." else "; no window with $missing reaches it.")
}

/**
 * For a repair after a refusal at the picture stage: the smallest-window sentence of every shape that one of [problems]
 * names (each begins with its shape's word), for every pack shot among [pictures], worked out over every size of
 * [formats]; the sentence of a campaign with several pack shots begins with the name of the product it is about.
 */
fun smallestWindowSentences(
    pictures: List<LabelledFacts>,
    problems: List<String>,
    formats: List<Format> = builtInFormats()
): List<String> {
    val shapes = planShapes.filter { shape -> problems.any { it.startsWith(shape.word + " ") } }
    val packShots = pictures.filter { it.facts.measured }
    return packShots.flatMap { picture ->
        shapes.mapNotNull { shape -> smallestWindowSentence(picture.facts, shape, formats)?.let { if (packShots.size == 1) it else "${picture.label}: $it" } }
    }
}
