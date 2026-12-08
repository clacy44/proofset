package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.render.contrastRatio
import io.github.clacy44.creative.pipeline.render.neededContrast
import io.github.clacy44.creative.pipeline.document.ColorRef
import io.github.clacy44.creative.pipeline.document.TextAccent
import io.github.clacy44.creative.pipeline.render.BrandTokens
import io.github.clacy44.creative.pipeline.render.resolveColor
import java.awt.Color

/**
 * The accent a text layer is written with: [spec]'s line, in the first of its colours that stands out against
 * [AccentSpec.on] by the rule the review applies to every word (WCAG ratio, [neededContrast]) at the size and weight
 * the layer is written at, and that is not [words], the colour the words themselves have; null
 * when none does, and the text is drawn in one colour. Nothing is refused. A colour the brand cannot resolve counts as not standing out; this never throws.
 */
internal fun headlineAccent(
    spec: AccentSpec,
    words: ColorRef,
    sizePx: Double,
    weight: Int,
    tokens: BrandTokens
): TextAccent? {
    val ground = resolveOrNull(spec.on, tokens) ?: return null
    val own = resolveOrNull(words, tokens)
    val needed = neededContrast(sizePx, weight)
    return spec.colors.firstOrNull { ref ->
        val colour = resolveOrNull(ref, tokens)
        colour != null && colour != own && contrastRatio(colour, ground) >= needed
    }?.let { TextAccent(spec.line, it) }
}

private fun resolveOrNull(ref: ColorRef, tokens: BrandTokens): Color? =
    try {
        resolveColor(ref, tokens)
    } catch (e: IllegalArgumentException) {
        null
    }
