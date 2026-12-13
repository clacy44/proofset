package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The share of a located box's width and height that the scene fit adds on every side before it asks whether the box is
 * in view: a located box is approximate.
 */
const val SCENE_BOX_MARGIN = 0.03

/** [facts]' subject with [SCENE_BOX_MARGIN] of its width and height added on every side, kept inside the photograph. */
internal fun paddedFacts(facts: PictureFacts): PictureFacts {
    val box = checkNotNull(facts.subject)
    val x0 = max(0.0, box.x - SCENE_BOX_MARGIN * box.w)
    val y0 = max(0.0, box.y - SCENE_BOX_MARGIN * box.h)
    val x1 = min(1.0, box.x + box.w + SCENE_BOX_MARGIN * box.w)
    val y1 = min(1.0, box.y + box.h + SCENE_BOX_MARGIN * box.h)

    return facts.copy(subject = Frac(x = x0, y = y0, w = x1 - x0, h = y1 - y0))
}

/**
 * [scenes] with each located subject padded by [SCENE_BOX_MARGIN], as [sceneFit] and [bestFit] ask whether it is in
 * view.
 */
internal fun paddedScenes(scenes: List<LabeledFacts>): List<LabeledFacts> =
    scenes.map { LabeledFacts(it.label, it.asset, paddedFacts(it.facts)) }

/**
 * Every focus word, [own] first and then nearest first by the distance between the crops they make, and in the order of
 * the list when two are as near.
 */
internal fun nearestFocuses(own: PictureFocus): List<PictureFocus> {
    val at = cropOf(own, MIN_ZOOM)

    fun distance(focus: PictureFocus): Double {
        val crop = cropOf(focus, MIN_ZOOM)
        return hypot(crop.focusX - at.focusX, crop.focusY - at.focusY)
    }

    return PictureFocus.entries.sortedWith(compareBy({ distance(it) }, { it.ordinal }))
}

/**
 * True when, with the crop the builder draws for [focus] and [zoom] ([drawnAt]), the located product of every one of
 * [scenes] is whole, inside the mask and uncovered in every one of [windows] that judges it.
 */
internal fun sceneProductShown(
    windows: List<HeroWindow>,
    scenes: List<LabeledFacts>,
    padded: List<LabeledFacts>,
    focus: PictureFocus,
    zoom: Int
): Boolean {
    return windows.all { window ->
        val crop = window.drawnAt(focus, zoom)

        scenes.indices.filter { window.judges(scenes[it]) }.all { index ->
            val paddedHero = measureHero(
                heroWindow = window,
                picture = padded[index],
                crop = crop,
                alone = true,
                sampled = false
            )

            paddedHero.cut <= EPSILON && measureHero(
                heroWindow = window,
                picture = scenes[index],
                crop = crop,
                alone = true
            ).let { it.masked <= 0.0 && it.covered <= PICTURE_MAX_COVERED }
        }
    }
}

/** The [focus] word and the [zoom], in percent, a picture is cropped with. */
internal data class FocusZoom(
    val focus: PictureFocus,
    val zoom: Int
)

/**
 * The pair for a scene's window: a scene is worth its surroundings, so the zoom is never raised. The answer's own pair
 * is kept when the located product of every one of [scenes] is whole (with [SCENE_BOX_MARGIN] added on every side of
 * its box), inside every window's mask and uncovered there. Otherwise the first pair that does, trying the answer's own
 * zoom and then each lower zoom in steps of 5 down to [MIN_ZOOM], each with every focus word, the one nearest the
 * answer's own first. Null when no pair does: the answer's own stays, and the rules report what they find.
 */
internal fun sceneFit(
    windows: List<HeroWindow>,
    scenes: List<LabeledFacts>,
    own: FocusZoom
): FocusZoom? {
    if (windows.isEmpty() || scenes.isEmpty())
        return null

    val padded = paddedScenes(scenes)
    val stepDown = if (own.zoom % FIT_ZOOM_STEP == 0) FIT_ZOOM_STEP else own.zoom % FIT_ZOOM_STEP
    val lower = generateSequence(own.zoom - stepDown) { it - FIT_ZOOM_STEP }.takeWhile { it >= MIN_ZOOM }
    val zooms = listOf(own.zoom) + lower
    val focuses = nearestFocuses(own.focus)

    return zooms.firstNotNullOfOrNull { zoom ->
        val shown = focuses.firstOrNull { focus -> sceneProductShown(windows, scenes, padded, focus, zoom) }
        shown?.let { FocusZoom(it, zoom) }
    }
}
