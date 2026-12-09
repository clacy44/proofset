package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument

/**
 * How far glyph ink may reach past a layer's box before it is called overflow. Text bounds are the tight ink, which can
 * pass the box by the swing of a descender or an italic overhang, and the renderer pads the ink by half a pixel.
 */
internal const val OVERFLOW_TOLERANCE_EM = 0.25

/** What the checks of one creative look at: the document, its pixels, the same pixels without the copy, and the render context. */
internal class CheckInput(
    val document: CreativeDocument,
    val rendered: RenderedDocument,
    val background: RenderedDocument,
    val renderContext: RenderContext,
) {
    private val groups = document.layers.filterIsInstance<GroupLayer>().associateBy { it.id }

    /** The layers that are drawn: visible themselves and in a visible group, and not fully transparent; groups are not layers to draw. */
    val shown: List<Layer> = document.layers.filter { layer ->
        val group = layer.groupId?.let { groups[it] }
        layer !is GroupLayer && layer.visible && group?.visible != false && layer.opacity * (group?.opacity ?: 1.0) > 0.0
    }

    val copyLayers: List<Layer> = shown.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }

    fun metrics(layer: Layer) = rendered.metrics[layer.id]

    fun effectiveOpacity(layer: Layer): Double = layer.opacity * (layer.groupId?.let { groups[it]?.opacity } ?: 1.0)
}

/** The checks of D.5 that read the document and its pixels; Review.kt adds the legal, brand-pixel and generated-image ones. */
internal fun documentChecks(input: CheckInput): List<CheckOutcome> =
    buildList {
        addAll(requiredContent(input))
        addAll(missingImages(input))
        addAll(missingGlyphs(input))
        addAll(textOverflow(input))
        addAll(copySpacing(input))
        addAll(safeArea(input))
        addAll(textContrast(input))
        addAll(logoMinSize(input))
        addAll(logoReadable(input))
        addAll(fontFallback(input))
        addAll(imageResolution(input))
        addAll(layoutDropped(input))
        addAll(textSqueezed(input))
    }

private fun pass(check: String, message: String) = CheckOutcome(check, Status.PASS, message)

internal fun List<CheckOutcome>.orPass(check: String, message: String): List<CheckOutcome> =
    ifEmpty { listOf(pass(check, message)) }

// A check that had nothing to measure says so, and never passes: PASS would claim a measurement that was not made.
internal fun notChecked(check: String, reason: String, layerId: String? = null) = CheckOutcome(check, Status.NOT_CHECKED, reason, layerId)

internal fun label(layer: Layer): String = "\"${layer.name}\""
