package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.look.LookRender
import io.github.clacy44.creative.studio.design.look.SentWords
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException

/** The most drawings a repair request carries: one for each of the first shapes its faults name. */
internal const val MAX_REPAIR_RENDERS = 3

/**
 * The size a drawing of [shape] is made at: the look's own size for the shapes it draws, and the one size of the shape
 * for the two it does not (the skyscraper and the landscape). Null for a class a plan does not write.
 */
internal fun repairFormatOf(shape: AspectClass): Format? {
    val id = when (shape) {
        AspectClass.TALL -> "half-page"
        AspectClass.PORTRAIT -> "social-portrait"
        AspectClass.SQUARE -> "social-square"
        AspectClass.SKYSCRAPER -> "skyscraper"
        AspectClass.LANDSCAPE -> "social-landscape"
        else -> return null
    }

    return builtInFormats().firstOrNull { it.id == id }
}

/**
 * The drawings a repair request shows the writer of the answer it refused: [accepted], the plan as the studio corrected
 * and fitted it, drawn exactly as a look is drawn (the stand-ins for the logo and for words the request did not send,
 * the longest side at [MAX_PROMPT_PICTURE_SIDE] pixels) in the size of each of [shapes], in the order of the plan's
 * shapes and at most [MAX_REPAIR_RENDERS]. Each picture is labeled "render 1: Half-page 300x600", "render 2: ..." in
 * the order sent. A size that does not build or draw is left out; the failure is logged by its class only, and a repair
 * is never refused or delayed for a drawing.
 */
internal suspend fun DesignPictures.repairRenders(
    context: LayoutContext,
    accepted: AcceptedPlan,
    hero: DesignPicture,
    sent: SentWords,
    shapes: Collection<AspectClass>
): List<LookRender> {
    val formats = planShapes.filter { it in shapes }.mapNotNull { repairFormatOf(it) }.take(MAX_REPAIR_RENDERS)
    val drawn = formats.mapNotNull { format ->
        try {
            lookRenders(context, accepted, hero, sent, listOf(format)).singleOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.error("The drawing of a repair request failed with an unexpected ${e.javaClass.name}.")

            null
        }
    }

    return labeledAsRenders(drawn)
}

/**
 * [renders] as the drawings of a repair request: the same bytes in the same order, each labeled "render 1: Half-page
 * 300x600", "render 2: ..." by its place among them.
 */
internal fun labeledAsRenders(renders: List<LookRender>): List<LookRender> =
    renders.mapIndexed { i, render ->
        val picture = render.picture

        LookRender(
            format = render.format,
            shape = render.shape,
            size = render.size,
            picture = PromptPicture(picture.bytes, picture.mimeType, "render ${i + 1}: ${render.size}")
        )
    }

/** The line of a repair request that says what a drawing is: "the tall shape at Half-page 300x600". */
internal fun renderedLine(render: LookRender): String = "the ${render.shape.word} shape at ${render.size}"
