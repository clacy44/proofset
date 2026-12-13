package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.drawnSubject
import kotlin.math.max
import kotlin.math.min

/** The crop of the story's own picture with where its product would lie, found by arithmetic: no build, no reading. */
internal class CropRank(
    val crop: StoryCrop,
    /** The largest share of a product that lies outside the window (cut off), over the pictures. */
    val cut: Double,
    /** The largest share of a product's height that lies in the head band or the foot band the apps cover, over the pictures. */
    val platform: Double,
    /** The smallest drawn product's area in px, over the pictures. */
    val size: Double
)

/** The story crops tried for a single photograph: every focus at the zooms 100 to 180 in steps of 10. */
internal val storyCrops: List<StoryCrop> = io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus.entries.flatMap { focus -> (100..180 step 10).map { StoryCrop(focus, it) } }

/**
 * Every crop of [crops] ranked for a story whose photograph fills [window] of a frame [frameHeight] px high with the apps covering the top [safeTop] px and
 * the foot from [frameHeight] less [safeBottom]: first the crops that cut no product, then the least of a product under a band, then the largest product.
 * The drawn box of a product is the one the picture rules use ([drawnSubject] over [coverSource]), so the crop is ranked as it would be drawn.
 */
internal fun rankedStoryCrops(
    pictures: List<LabeledFacts>,
    window: Box,
    frameHeight: Double,
    safeTop: Double,
    safeBottom: Double,
    crops: List<StoryCrop> = storyCrops
): List<CropRank> {
    val located = pictures.filter { it.facts.subject != null }

    if (located.isEmpty())
        return emptyList()

    val footEdge = frameHeight - safeBottom

    return crops.map { storyCrop ->
        val (focusX, focusY) = focusPointOf(storyCrop.focus)
        val crop = Crop(focusX, focusY, storyCrop.zoom / 100.0)
        val drawn = located.map { picture ->
            val facts = picture.facts
            drawnSubject(facts, checkNotNull(facts.subject), window, coverSource(facts.width.toDouble(), facts.height.toDouble(), window, crop))
        }
        val cut = drawn.maxOf { 1.0 - overlap(it, window) / (it.width * it.height) }
        val platform = drawn.maxOf { box -> (span(box.y, box.y + box.height, 0.0, safeTop) + span(box.y, box.y + box.height, footEdge, frameHeight)) / box.height }

        CropRank(storyCrop, cut.coerceIn(0.0, 1.0), platform.coerceIn(0.0, 1.0), drawn.minOf { it.width * it.height })
    }.sortedWith(compareBy({ if (it.cut <= CUT_NONE) 0 else 1 }, { it.platform }, { -it.size }))
}

/** The share of a drawn product that may lie outside the window and still count as whole. */
private const val CUT_NONE = 0.01

private fun overlap(a: Box, b: Box): Double =
    max(0.0, min(a.x + a.width, b.x + b.width) - max(a.x, b.x)) * max(0.0, min(a.y + a.height, b.y + b.height) - max(a.y, b.y))

private fun span(from: Double, to: Double, bandFrom: Double, bandTo: Double): Double = max(0.0, min(to, bandTo) - max(from, bandFrom))
