package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.leftOut

/**
 * The lines [template] leaves out or squeezes in each of [formats] with the campaign's own copy, each as the size
 * and the slot; a size that does not build is told as well. A stroke that stands in another corner is drawn, so it is not told.
 */
internal fun leftOutOf(template: Template, formats: List<Format>, plan: DesignPlan): Set<String> {
    val proofOf = plan.context.proof

    return formats.flatMap { format ->
        val built = buildDocument(
            template = template,
            format = format,
            content = plan.context.marketContent,
            tokens = proofOf.tokens,
            fonts = proofOf.fonts
        )

        when (built) {
            is BuildResult.Built -> built.document.origin?.let { origin ->
                val dropped = origin.leftOut().map { "${format.id} left out $it" }

                dropped + origin.squeezed.map { "${format.id} squeezed ${it.slot}" }
            }.orEmpty()
            else -> listOf("${format.id} does not build")
        }
    }.toSet()
}
