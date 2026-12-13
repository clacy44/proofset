package io.github.clacy44.creative.studio.design.choices

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest

/**
 * The style and the density of [request], or a 400: a revision is sent neither, each is one of its words, and a pair
 * that cannot be met (a style that carries too few decorations for a density) is refused with the sentence that names
 * the pair and what the style allows. Checked before any work starts.
 */
internal fun checkedChoices(request: GenerateLayoutsRequest): DesignChoices {
    if (request.fromLayoutId != null && (request.style != null || request.density != null))
        throw badRequest(REVISION_CHOICES_SENTENCE)

    val style = request.style?.let { sent ->
        Style.entries.firstOrNull { it.directionWord() == sent }
            ?: throw badRequest(unknownWordSentence("style", Style.entries.map { it.directionWord() }, sent))
    }
    val density = request.density?.let { sent ->
        Density.entries.firstOrNull { it.directionWord() == sent }
            ?: throw badRequest(unknownWordSentence("density", Density.entries.map { it.directionWord() }, sent))
    }

    if (style != null && density != null)
        pairRefusal(style, density)?.let { throw badRequest(it) }

    return DesignChoices(style, density)
}
