package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildCounts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.LOGO_GAP
import io.github.clacy44.creative.pipeline.template.layout.LOGO_WORDS_GAP_FLOOR_PX
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.plan.fit.EPSILON
import io.github.clacy44.creative.pipeline.template.plan.fit.paddedFacts
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.drawnSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.intersection
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import java.awt.geom.Rectangle2D
import kotlin.math.max
import kotlin.math.min

// A photograph of a scene is drawn nearly whole at every size, so its located product is small everywhere. A plan holds one zoom for a class and the fit must keep every product of the campaign whole in
// it, so the widest product would cap the zoom of the smallest. Here the crop is decided for one window of one build, from the located box of its own photograph, once everything over the picture is final.

/** The share of its window's area that the located box of the product takes once the window is drawn closer on it. */
internal const val HERO_TARGET_AREA = 0.15

/** The fewest pixels of the source photograph that one drawn pixel covers: a photograph is not drawn larger than four thirds of its own pixels. */
internal const val HERO_MIN_SOURCE_PER_DRAWN = 0.75

/** The greatest zoom a window is drawn closer at. The plan's own greatest is a rule for what a plan may write; this crop is decided at build, and what stops it is the window, what lies over the picture and the pixels. */
internal const val CLOSER_MAX_ZOOM = 4.0

/** The share of the window's shorter side that the product's box keeps from every edge of the window: a product is never drawn against the edge of its window. */
internal const val CLOSER_EDGE_SHARE = 0.1

/** The step the zoom goes up by: the fit's, 5 percent. */
private const val CLOSER_ZOOM_STEP = 0.05

/** How much more zoom than the template's a crop must have to count as drawn closer (rounding). */
internal const val CLOSER_ZOOM_GAIN = 1e-9

/** How far a box may lie outside a window and still be taken to lie inside it (rounding). */
private const val CLOSER_EDGE_TOLERANCE = 1e-6

/**
 * Whether a build of [template] at [format] with [content] may draw its single photograph closer on the product ([closerCrop]): a directed design whose photograph is placed by the plan and not exactly at a size that has
 * no safe area of its own, or at the story's real frame (a tall size with a safe area of its own, laid out with the template's story, whose photograph the law anchors and the closer starts from); never in the story's virtual
 * frame. The window has no mask (the boxes here do not read an outline), the content has a located product of a scene ([HeroSubject.scene]) and no cut-out. A pack shot's pair is ranked by the product's size when the
 * plan is fitted, so a pack shot is never touched. The builder and the readers ask this one function.
 */
internal fun closerAdmits(options: BuildOptions, template: Template, format: Format, spec: HeroSpec, content: CreativeContent): Boolean =
    options.productCloser &&
        template.directed &&
        (if (format.safeArea == null) !spec.exact else template.story != null && aspectClassOf(format) == AspectClass.TALL) &&
        spec.mask == null &&
        content.product == null &&
        content.heroSubject?.scene == true

/**
 * The part of the frame of [format] that a drawn product box must lie in at the story: from the head band's line to the foot band's line, each less the air the logo's plate keeps from a band
 * ([plateEdgeFloor] of [short], the frame's shorter side); null at a size with no safe area of its own, which has no band.
 */
internal fun closerKeepIn(format: Format, short: Double): Box? {
    val safeArea = format.safeArea ?: return null
    val air = plateEdgeFloor(short)

    return Box(0.0, safeArea.top + air, format.width.toDouble(), format.height - safeArea.top - safeArea.bottom - 2 * air)
}

/**
 * How far a product's padded box keeps from everything that lies over the picture at [format], where [short] is the frame's shorter side: [CLEARANCE] of it, and at the story, the gap the law keeps the words
 * and the logo's plate from a product too ([LOGO_GAP] of it, at least [LOGO_WORDS_GAP_FLOOR_PX] px).
 */
internal fun closerClearance(format: Format, short: Double): Double =
    if (format.safeArea == null) CLEARANCE * short else max(CLEARANCE * short, max(LOGO_GAP * short, LOGO_WORDS_GAP_FLOOR_PX))

/** What [closerCrop] decided and why it stopped: the crop (null where the window stays as it is) and the word that says what ended the search. */
internal class CloserDecision(val crop: Crop?, val stop: String, val before: Double, val after: Double)

/**
 * The crop of [window] that draws the located [subject] closer than [plain], the crop the template's own pair gives, or null when the window is to stay as it is. It is a function of the window as the build has
 * it once every layer over the picture is final ([HeroWindow.obstacles]); the readers ask it of the window read from the built document, so the builder and the readers draw the same crop.
 *
 * It acts only from a clean crop: [plain] shows the product's padded box ([SCENE_BOX_MARGIN]) whole, in view and clear of every obstacle, and the window does not lie under words (a full photograph with words on it: the
 * ground under the words is measured from the photograph's pixels, which a crop changes). Where the located box already takes [HERO_TARGET_AREA] of the window, nothing changes. Otherwise the zoom goes up in steps
 * of the fit's 5 percent to [CLOSER_MAX_ZOOM] at the plain focus and then at the anchored one (the product keeps the place [plain] draws it at, moved inward as far as [CLOSER_EDGE_SHARE] needs), and the crop is the
 * least zoom at which the box takes the share, or the last valid one before the step that fails. A step is valid when the padded box lies in the window's view; the box keeps [CLOSER_EDGE_SHARE] of the window's shorter
 * side from every edge of the window; the padded box, grown by [clearance], meets no obstacle; and one drawn pixel covers at least [HERO_MIN_SOURCE_PER_DRAWN] source pixels. The crop chosen is measured once, as the
 * picture rules measure a scene's product (cut, mask, cover and the line across it); where it is not clean the window stays as it is, so no finding can exist that the template's crop did not have.
 */
internal fun closerCrop(window: HeroWindow, subject: HeroSubject, plain: Crop, clearance: Double, counts: BuildCounts?, keepIn: Box? = null): Crop? =
    closerDecide(window, subject, plain, clearance, counts, keepIn).crop

/** The word for what bars a closer from [window] whatever the crop: "mask" where it has an outline or a product of its own, "words" where it lies under words; null where one may be looked for. */
private fun closerBarred(window: HeroWindow): String? = when {
    window.mask != null || window.product != null -> "mask"
    // A window that lies under words is never drawn closer.
    window.over.any { (it is Layer.Text || it is Layer.Cta) && intersection(boxOf(it), window.window) != null } -> "words"
    else -> null
}

/**
 * What the closer measures a window's product with, for one window and one located subject: the located box ([facts]) and its padded box ([padded]) drawn at a crop ([boxAt]), the share of the window's area a
 * box takes, and whether a crop is valid ([invalid]) and clean ([clean]). [closerDecide] and [closerStands] ask the same object, so a crop that is drawn is judged with the arithmetic that chose it.
 */
private class CloserGeometry(
    private val window: HeroWindow,
    private val subject: HeroSubject,
    keepIn: Box?
) {

    val facts = PictureFacts(subject.width, subject.height, PictureKind.SCENE, Frac(subject.x, subject.y, subject.w, subject.h), null)
    val padded = paddedFacts(facts)
    val iw = subject.width.toDouble()
    val ih = subject.height.toDouble()
    val edge = CLOSER_EDGE_SHARE * min(window.window.width, window.window.height)

    private val area = window.window.width * window.window.height
    private val edgeBox = Box(window.window.x + edge, window.window.y + edge, window.window.width - 2 * edge, window.window.height - 2 * edge)

    /** Where a drawn box may lie: inside the edge share of the window and, where there is a [keepIn], inside it; null where nothing is left. */
    private val inner: Box? = if (keepIn == null) edgeBox else intersection(edgeBox, keepIn)

    /** Where [inner] begins and ends across and down, as distances from the window's left and top side; the edge share where nothing else limits the box. */
    val lowX = if (keepIn == null) edge else (inner?.x ?: edgeBox.x) - window.window.x
    val highX = if (keepIn == null) window.window.width - edge else (inner?.let { it.x + it.width } ?: edgeBox.x) - window.window.x
    val lowY = if (keepIn == null) edge else (inner?.y ?: edgeBox.y) - window.window.y
    val highY = if (keepIn == null) window.window.height - edge else (inner?.let { it.y + it.height } ?: edgeBox.y) - window.window.y

    /** Whether [keepIn] and the window's edge share leave no room for a box. */
    val barred: Boolean = inner == null

    /** The box of [of] as it is drawn in the window at [crop]. */
    fun boxAt(of: PictureFacts, crop: Crop): Box {
        val box = checkNotNull(of.subject)

        return drawnSubject(of, box, window.window, coverSource(iw, ih, window.window, crop))
    }

    /** The share of the window's area that [box] takes. */
    fun share(box: Box): Double = box.width * box.height / area

    /** Whether [box] lies inside [outer], to the rounding of [CLOSER_EDGE_TOLERANCE]. */
    fun within(box: Box, outer: Box): Boolean =
        box.x >= outer.x - CLOSER_EDGE_TOLERANCE &&
            box.y >= outer.y - CLOSER_EDGE_TOLERANCE &&
            box.x + box.width <= outer.x + outer.width + CLOSER_EDGE_TOLERANCE &&
            box.y + box.height <= outer.y + outer.height + CLOSER_EDGE_TOLERANCE

    /** Whether [box] grown by [room] on every side meets something that lies over the picture. */
    fun blocked(box: Box, room: Double): Boolean {
        val grown = Rectangle2D.Double(box.x - room, box.y - room, box.width + 2 * room, box.height + 2 * room)

        return window.obstacles.any { it.intersects(grown) }
    }

    /**
     * The word for why no closer is looked for from [plain], whose located box [before] is drawn: "target" where it already takes [HERO_TARGET_AREA], "unclean" where its padded box is not whole in [view] or
     * meets something over the picture; null where one is looked for.
     */
    fun plainStop(before: Box, plain: Crop, view: Box): String? {
        if (share(before) >= HERO_TARGET_AREA)
            return "target"

        val paddedBefore = boxAt(padded, plain)

        if (!within(paddedBefore, view))
            return "unclean"

        return if (blocked(paddedBefore, 0.0)) "unclean" else null
    }

    /** Null when [crop] is valid, else the word for the first thing that is wrong with it. */
    fun invalid(crop: Crop, view: Box, clearance: Double): String? {
        val drawn = boxAt(facts, crop)
        val around = boxAt(padded, crop)
        val limit = inner ?: return "band"

        return when {
            !within(around, view) -> "view"
            !within(drawn, limit) -> "edge"
            blocked(around, clearance) -> "obstacle"
            subject.w * iw / drawn.width < HERO_MIN_SOURCE_PER_DRAWN -> "pixels"
            else -> null
        }
    }

    /** Whether [crop] is measured clean, as the picture rules measure a scene's product (padded, with the points sampled and the lines); counts the one measure it runs in [counts]. */
    fun clean(crop: Crop, counts: BuildCounts?): Boolean {
        counts?.let { it.closerChecks++ }
        val measure = measureHero(
            heroWindow = window,
            picture = LabeledFacts("product", "", padded),
            crop = crop,
            alone = true,
            sampled = true,
            lines = true
        )

        return !(measure.cut > EPSILON || measure.covered > 0.0 || measure.masked > 0.0 || measure.crossedBy != null)
    }
}

/**
 * Whether [crop] stands in [window] as a crop that [closerDecide] could have chosen: the window has a view and no mask and no product of its own, [crop] is valid ([CloserGeometry.invalid]: the padded box in view, the
 * located box off the edge, clear of everything over the picture by [clearance], sharp) and is measured clean. It asks nothing of the template's crop, so a crop that was decided against other layers can be asked
 * whether it still stands against these. The one measure it runs is counted in [counts].
 */
internal fun closerStands(window: HeroWindow, subject: HeroSubject, crop: Crop, clearance: Double, counts: BuildCounts?, keepIn: Box? = null): Boolean {
    val view = window.view ?: return false

    if (window.mask != null || window.product != null)
        return false

    val geometry = CloserGeometry(window, subject, keepIn)

    return geometry.invalid(crop, view, clearance) == null && geometry.clean(crop, counts)
}

/**
 * Whether [crop], a crop that was decided for the window as another build had it, may be drawn in [window] in the place of the closer's own decision from [plain]: the closer would have looked for a crop here at all
 * (the window has a view, no mask or product and no words over it, the product is not already at [HERO_TARGET_AREA] at [plain] and is clean there), [crop] draws the window closer than [plain], and [crop] stands
 * ([closerStands]). The finishing trials and a studio rebuild of a saved creative ask this one function.
 */
internal fun closerCarries(window: HeroWindow, subject: HeroSubject, plain: Crop, crop: Crop, clearance: Double, counts: BuildCounts?, keepIn: Box? = null): Boolean {
    val view = window.view ?: return false

    if (closerBarred(window) != null || crop.zoom <= plain.zoom + CLOSER_ZOOM_GAIN)
        return false

    val geometry = CloserGeometry(window, subject, keepIn)

    if (geometry.plainStop(geometry.boxAt(geometry.facts, plain), plain, view) != null)
        return false

    return closerStands(window, subject, crop, clearance, counts, keepIn)
}

/** [closerCrop] with the reason it stopped. */
internal fun closerDecide(window: HeroWindow, subject: HeroSubject, plain: Crop, clearance: Double, counts: BuildCounts?, keepIn: Box? = null): CloserDecision {
    fun none(stop: String, before: Double = 0.0) = CloserDecision(null, stop, before, before)

    val view = window.view ?: return none("view")
    closerBarred(window)?.let { return none(it) }

    val geometry = CloserGeometry(window, subject, keepIn)
    val facts = geometry.facts
    val before = geometry.boxAt(facts, plain)
    val start = geometry.share(before)
    geometry.plainStop(before, plain, view)?.let { return none(it, start) }

    if (geometry.barred)
        return none("band", start)

    val keptX = (before.x + before.width / 2 - window.window.x) / window.window.width
    val keptY = (before.y + before.height / 2 - window.window.y) / window.window.height

    // Where a product [size] long, whose middle stands at the share [kept] of an extent, starts in a window of [extent]: its place, moved in to lie between [low] and [high] (the edge share, and the band air at the story) where it must be.
    fun startOf(kept: Double, size: Double, extent: Double, low: Double, high: Double): Double = (kept * extent - size / 2).coerceIn(low, max(low, high - size))

    fun anchored(zoom: Double): Crop {
        val pair = Crop(plain.focusX, plain.focusY, zoom)
        val source = coverSource(geometry.iw, geometry.ih, window.window, pair)
        val ratio = window.window.width / source.width
        val size = geometry.boxAt(facts, pair)
        val sx = subject.x * geometry.iw - startOf(keptX, size.width, window.window.width, geometry.lowX, geometry.highX) / ratio
        val sy = subject.y * geometry.ih - startOf(keptY, size.height, window.window.height, geometry.lowY, geometry.highY) / ratio

        return Crop(((sx + source.width / 2) / geometry.iw).coerceIn(0.0, 1.0), ((sy + source.height / 2) / geometry.ih).coerceIn(0.0, 1.0), zoom)
    }

    fun candidates(zoom: Double): List<Crop> = listOf(Crop(plain.focusX, plain.focusY, zoom), anchored(zoom))

    var best: Crop? = null
    var stop = "ceiling"
    var zoom = plain.zoom + CLOSER_ZOOM_STEP

    while (zoom <= CLOSER_MAX_ZOOM + CLOSER_EDGE_TOLERANCE) {
        val tried = candidates(zoom).map { it to geometry.invalid(it, view, clearance) }
        val found = tried.firstOrNull { it.second == null }?.first

        if (found == null) {
            stop = tried.first().second ?: "view"
            break
        }

        best = found

        if (geometry.share(geometry.boxAt(facts, found)) >= HERO_TARGET_AREA) {
            stop = "target"
            break
        }

        zoom += CLOSER_ZOOM_STEP
    }

    val chosen = best ?: return none(stop, start)

    // The crop the boxes chose is measured once, as the picture rules measure a scene's product: padded, with the points sampled and the lines.
    if (!geometry.clean(chosen, counts))
        return none("check", start)

    return CloserDecision(chosen, stop, start, geometry.share(geometry.boxAt(facts, chosen)))
}
