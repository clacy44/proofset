package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.softDepths
import io.github.clacy44.creative.pipeline.template.plan.direct.law.withSoftEdge
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.word

// A photo-led design sets its photograph in a window beside the ground where the full photograph's scrim would cover the located
// product, and a window has a straight edge. This stage, the last of the fit, makes that edge soft where it can do so without touching
// the product.

/**
 * [accepted] with the edge between the photograph's window and the ground made soft in every class of a photo-led full photograph whose
 * scenes have a located product ([SoftEdging]), and one [Mend] that says which classes took it; the plan as it was, with no mend, for
 * any other design (another style, another arrangement, a pack shot or a product cut out among the pictures, no located scene) and for
 * the strip, whose window is too small. The
 * shapes of the answer are none: the studio changed no zoom and no focus. The same plan and pictures give the same answer.
 */
internal fun softenedPlan(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): FittedPlan {
    val unchanged = FittedPlan(accepted = accepted, shapes = emptyList())
    val direction = accepted.plan.direction ?: return unchanged
    val scenes = pictures.filter { it.facts.located }
    val photoLed = direction.arrangement == Arrangement.FULL && direction.style == Style.PHOTO_LED

    if (!photoLed || scenes.isEmpty() || pictures.any { it.facts.measured })
        return unchanged

    val softening = SoftEdging(formats, content, tokens, fonts, scenes)
    var current = accepted
    val softened = mutableListOf<AspectClass>()

    for (shape in writtenShapes(accepted.plan) - AspectClass.STRIP) {
        val next = softening.soften(current, shape) ?: continue

        current = next
        softened += shape
    }

    if (softened.isEmpty())
        return unchanged

    // The sentence names its classes itself, so it is told of the whole plan (no class), as the words' sentences are (LawWords.kt).
    val mend = Mend(null, MendKind.FILL, softSentence(softened))

    return FittedPlan(accepted = current, shapes = emptyList(), mends = listOf(mend))
}

/** The one sentence that names every class of [shapes] that took the soft edge. */
private fun softSentence(shapes: List<AspectClass>): String {
    val names = shapes.map { "the ${it.word}" }
    val list = if (names.size == 1) names.single() else names.dropLast(1).joinToString(", ") + " and " + names.last()
    val verbs = if (names.size == 1) "runs the photograph on under the ground's edge and fades" else "run the photograph on under the ground's edge and fade"

    return "${list.replaceFirstChar { it.uppercase() }} $verbs the ground out over it, so that the two read as one picture."
}

/** The soft edge of one class at a time ([softenedPlan]): the located product of each of [scenes] must stay shown and clear of the fade. */
internal class SoftEdging(
    private val formats: List<Format>,
    private val content: CreativeContent,
    private val tokens: BrandTokens,
    private val fonts: FontRegistry,
    private val scenes: List<LabeledFacts>
) {

    private val padded = paddedScenes(scenes)

    /**
     * [accepted] with the window of [shape] given a soft edge ([withSoftEdge]) of the first depth, the deepest first, at which the product
     * of every scene is still shown at the plan's own crop and no fade of any window lies over its padded box; null when the class has no
     * plain window or the fade would reach the product at every depth (the window keeps its straight edge).
     */
    fun soften(accepted: AcceptedPlan, shape: AspectClass): AcceptedPlan? {
        val layout = accepted.plan.layouts[shape] ?: return null
        val picture = layout.picture ?: return null
        val own = FocusZoom(picture.focus, picture.zoom)

        return layout.softDepths().firstNotNullOfOrNull { depth ->
            val plan = accepted.plan.withLayout(shape, layout.withSoftEdge(depth))
            val softer = (compilePlan(plan, accepted.template.id) as? PlanResult.Ok)?.let { AcceptedPlan(plan, it.value) }

            softer?.takeIf { clear(it, shape, own) }
        }
    }

    private fun clear(accepted: AcceptedPlan, shape: AspectClass, own: FocusZoom): Boolean {
        val windows = heroWindowsOf(
            template = accepted.template,
            shape = shape,
            formats = formats,
            content = content,
            tokens = tokens,
            fonts = fonts,
            pictures = scenes,
            ownCrop = { format -> storyCropAt(accepted, shape, format) ?: placementCropAt(accepted, shape, format) }
        )

        return windows.isNotEmpty() && sceneFit(windows, scenes, own) == own && windows.none { window ->
            val crop = window.drawnAt(own.focus, own.zoom)

            scenes.indices.filter { window.judges(scenes[it]) }.any { index ->
                val drawn = measureHero(heroWindow = window, picture = padded[index], crop = crop, alone = true, sampled = false).drawn

                window.scrimOver(drawn)
            }
        }
    }
}
