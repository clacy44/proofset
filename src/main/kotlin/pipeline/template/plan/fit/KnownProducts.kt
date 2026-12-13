package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM

/**
 * The pictures of a campaign whose product's box the studio knows, in any mix: the pack shots and cut-outs, whose box is measured
 * ([measured]), and the scenes whose product was located ([located]). A window passes ([fit]) when every one of them is whole in
 * it: a pack shot by the pair [bestFit] finds, a scene by the test [sceneFit] uses ([sceneProductShown]), and a window that
 * passes for one photograph and cuts another's product does not pass.
 */
internal class KnownProducts(pictures: List<LabeledFacts>) {
    val measured: List<LabeledFacts> = pictures.filter { it.facts.measured }
    val located: List<LabeledFacts> = pictures.filter { it.facts.located }

    /** The pictures with a known box, in the order of [pictures]. */
    val pictures: List<LabeledFacts> = pictures.filter { it.facts.measured || it.facts.located }

    private val padded = paddedScenes(located)

    val isEmpty: Boolean get() = pictures.isEmpty()

    /** What a mend calls what is shown whole: the pack of a campaign of pack shots, else the product. */
    val noun: String get() = if (located.isEmpty()) "pack" else "product"

    /** True when the located product of every scene is whole, inside the masks and uncovered in every one of [windows] at [focus], [zoom]. */
    fun shown(windows: List<HeroWindow>, focus: PictureFocus, zoom: Int): Boolean =
        located.isEmpty() || sceneProductShown(windows, located, padded, focus, zoom)

    /**
     * The pair that shows every known product whole in [windows] among those [allowed] says yes to. With a pack shot among them it is
     * the pair [bestFit] finds, the largest at the size [floor]; with scenes only it is the first pair of [sceneFit]'s order (the zoom
     * from [own]'s down, the focus words nearest [own]'s first), and the zoom is never raised. Null when no pair does.
     */
    fun fit(
        windows: List<HeroWindow>,
        own: FocusZoom,
        floor: Double,
        allowed: (PictureFocus, Int) -> Boolean = { _, _ -> true }
    ): FitChoice? {
        if (measured.isNotEmpty())
            return bestFit(windows, measured, own, floor) { focus, zoom -> allowed(focus, zoom) && shown(windows, focus, zoom) }

        if (windows.isEmpty())
            return null

        val step = if (own.zoom % FIT_ZOOM_STEP == 0) FIT_ZOOM_STEP else own.zoom % FIT_ZOOM_STEP
        val zooms = listOf(own.zoom) + generateSequence(own.zoom - step) { it - FIT_ZOOM_STEP }.takeWhile { it >= MIN_ZOOM }
        val focuses = nearestFocuses(own.focus)
        val pair = zooms.asSequence()
            .flatMap { zoom -> focuses.asSequence().map { FocusZoom(it, zoom) } }
            .firstOrNull { allowed(it.focus, it.zoom) && shown(windows, it.focus, it.zoom) }

        return pair?.let { FitChoice(it.focus, it.zoom, sizeAt(windows, it)) }
    }

    /** The share of the artboard the smallest located product is drawn at in [windows] with the crop of [pair]. */
    private fun sizeAt(windows: List<HeroWindow>, pair: FocusZoom): Double = windows.flatMap { window ->
        val crop = window.drawnAt(pair.focus, pair.zoom)

        located.filter { window.judges(it) }.map {
            measureHero(heroWindow = window, picture = it, crop = crop, alone = true, sampled = false).size
        }
    }.minOrNull() ?: 0.0
}
