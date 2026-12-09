package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import java.awt.Color

/**
 * The accent a text layer is written with: [spec]'s line, in the first of its colors that stands out against
 * [AccentSpec.on] by the rule the review applies to every word (WCAG ratio, [neededContrast]) at the size and weight
 * the layer is written at, and that is not [words], the color the words themselves have; null when none does, and the
 * text is drawn in one color. Nothing is refused. A color the brand cannot resolve counts as not standing out; this
 * never throws.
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
        val color = resolveOrNull(ref, tokens)
        color != null && color != own && contrastRatio(color, ground) >= needed
    }?.let { TextAccent(spec.line, it) }
}

private fun resolveOrNull(ref: ColorRef, tokens: BrandTokens): Color? =
    try {
        resolveColor(ref, tokens)
    } catch (_: IllegalArgumentException) {
        null
    }
