package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.style.AccentPlate
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.colorDifference
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import java.awt.Color

/**
 * The accent a text layer is written with: [spec]'s line or word, in the first of its colors that stands out against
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
    tokens: BrandTokens,
    plates: Boolean = false
): TextAccent? {
    val ground = resolveOrNull(spec.on, tokens) ?: return null
    val own = resolveOrNull(words, tokens)
    val needed = neededContrast(sizePx, weight)

    if (plates)
        platedAccent(spec, own, ground, needed, tokens)?.let { return it }

    return spec.colors.firstOrNull { ref ->
        val color = resolveOrNull(ref, tokens)
        color != null && color != own && contrastRatio(color, ground) >= needed
    }?.let { TextAccent(spec.line, it, spec.target, spec.font) }
}

/** The smallest CIE76 color difference between a plate and the ground it lies on for the plate to show as a plate. */
private const val PLATE_VISIBLE = 20.0

/**
 * The accent kept as a plate: the brand's own color (the first of [spec]'s colors) when letters in it would not stand out on the [ground]
 * ([needed] contrast), the plate differs from the ground by at least [PLATE_VISIBLE] (a plate the color of its ground would be no plate, and the
 * word would look like the others), and the brand's on-color reads on it; then the word is set in that on-color on a plate of the brand
 * color. Null otherwise, and the first color that stands out is taken as it always was.
 */
private fun platedAccent(spec: AccentSpec, own: Color?, ground: Color, needed: Double, tokens: BrandTokens): TextAccent? {
    val plateRef = spec.colors.firstOrNull() ?: return null
    val ink = plateInkOf(plateRef) ?: return null
    val plate = resolveOrNull(plateRef, tokens) ?: return null
    val letters = resolveOrNull(ink, tokens) ?: return null

    val fails = contrastRatio(plate, ground) < needed
    val shows = colorDifference(plate, ground) >= PLATE_VISIBLE
    val reads = contrastRatio(letters, plate) >= needed

    return if (plate != own && fails && shows && reads) TextAccent(spec.line, ink, spec.target, spec.font, AccentPlate(plateRef)) else null
}

/** The color that reads on a plate of [plate]: the brand's on-color for its accent or its primary; null for any other. */
private fun plateInkOf(plate: ColorRef): ColorRef? = when (plate) {
    "brand:accent" -> "brand:onAccent"
    "brand:primary" -> "brand:onPrimary"
    else -> null
}

private fun resolveOrNull(ref: ColorRef, tokens: BrandTokens): Color? =
    try {
        resolveColor(ref, tokens)
    } catch (_: IllegalArgumentException) {
        null
    }
