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
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan

/**
 * True when the exact placement that [laid] keeps for [shape] ([placedAnchor]) stands every product clear in every size of the class, the story's frame included, at the anchored crop ([placementCropAt]).
 * The products are the ones the clearing placed the photograph for, a cut-out's exact box as well as a scene's located one ([clearingScenes]): a placement is judged in the story's frame against the same
 * pictures it was found for, by the same function ([standsClear]). False for a class with no placement, and where there is no product to judge or no window to read.
 */
internal fun placementStandsClear(
    laid: AcceptedPlan,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Boolean {
    val anchor = placedAnchor(laid, shape) ?: return false
    val zoom = laid.plan.layouts[shape]?.picture?.zoom ?: return false
    val placedFor = clearingScenes(pictures)
    val windows = heroWindowsOf(laid.template, shape, formats, content, tokens, fonts, KnownProducts(pictures).pictures, ownCrop = { format -> placementCropAt(laid, shape, format) })

    return windows.isNotEmpty() && placedFor.isNotEmpty() && standsClear(windows, placedFor, paddedScenes(placedFor), Crop(anchor.x, anchor.y, zoom / 100.0))
}

/**
 * The last resort: the story is not derived (storyRows 0) and follows the square's layout in its own frame, as before the story
 * law. Taken only where the pack is whole in that frame: the story's window is then one of the square class's, so the square's pair and the
 * tall class's are fitted again (the pair each has first), and the story leaves out or squeezes no slot that the story the plan has does not.
 * A class that keeps an exact placement is not fitted again but kept, where its anchor stands the product clear in every size of the class. Null otherwise, which leaves the class as it is.
 */
internal fun unbornStory(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): RelaidWindow? {
    val products = KnownProducts(pictures)
    val stories = formats.filter { it.safeArea != null && it.height > it.width }
    val baseline = leftOutAt(accepted.template, stories, content, tokens, fonts)
    val plan = accepted.plan.copy(storyRows = 0)
    val template = (compilePlan(plan, accepted.template.id) as? PlanResult.Ok)?.value ?: return null

    if (template.story != null || checkPlan(plan).isNotEmpty() || !leftOutAt(template, stories, content, tokens, fonts).all { it in baseline })
        return null

    val laid = AcceptedPlan(plan, template)

    fun pairOf(shape: AspectClass): Pair<ShapeLayout, FitChoice>? {
        val layout = plan.layouts[shape] ?: return null
        val picture = layout.picture ?: return null
        val own = FocusZoom(picture.focus, picture.zoom)

        // A class whose full photograph the studio placed exactly keeps its zoom and its anchor, as the fit of the windows keeps it: no pair of named focus and zoom is asked of it, since the build draws the
        // anchor whatever pair is written. The story this plan now lays in the square's frame draws that anchor too, so the class is kept as it is where the product stands clear in every size of it, the
        // story's included, at the anchored crop, and the story is not taken otherwise.
        if (placedAnchor(laid, shape) != null)
            return if (placementStandsClear(laid, shape, formats, content, tokens, fonts, pictures)) layout to FitChoice(picture.focus, picture.zoom, 0.0) else null

        val windows = heroWindowsOf(template, shape, formats, content, tokens, fonts, products.pictures)
        val floor = sizeFloor(shape)
        val choice = products.fit(windows, own, floor) ?: return null

        return layout.copy(picture = picture.copy(focus = choice.focus, zoom = choice.zoom)) to choice
    }

    val tall = pairOf(AspectClass.TALL) ?: return null
    val square = pairOf(AspectClass.SQUARE) ?: return null
    val sentence = "The story follows the square's layout in its own frame, since no count of rows shows the whole ${products.noun} in the story's window."

    return RelaidWindow(tall.first, tall.second, Mend(AspectClass.TALL, MendKind.WINDOW_CUT, sentence), 0, mapOf(AspectClass.SQUARE to square.first))
}
