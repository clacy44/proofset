package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.limitRatio
import io.github.clacy44.creative.pipeline.render.color.missedRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import java.awt.Color
import java.util.Locale

/** The color of a tinted photograph's tint over a black photograph ([overBlack]) and over a white one ([overWhite]). */
internal data class TintExtremes(
    val overBlack: Color,
    val overWhite: Color
)

/**
 * The two colors a tinted photograph can be at its extremes: its tint color over a black photograph and over a white
 * one. A tinted picture is drawn in grays moved toward the tint by [amount] percent (render/ImageTone.kt), so every
 * point of it lies between these two, and words that read against both read against the whole photograph.
 */
internal fun tintExtremes(tint: Color, amount: Int): TintExtremes {
    fun at(gray: Int, channel: Int) = (gray * (100 - amount) + channel * amount + 50) / 100
    fun over(gray: Int) = Color(at(gray, tint.red), at(gray, tint.green), at(gray, tint.blue))

    return TintExtremes(over(0), over(255))
}

/**
 * Why words laid on a tinted photograph of [document] cannot be read on it: for every visible text that meets the box
 * of a tinted picture, the words must reach the contrast their size and weight need ([neededContrast]) against the tint
 * over black and against the tint over white, the worst cases of any photograph. A tint that is too light under light
 * words, or too dark under dark ones, or a mid tint under either, is told with the two ratios it has. One sentence for
 * each text and tinted picture.
 */
internal fun tintGroundProblems(document: CreativeDocument, renderContext: RenderContext): List<String> {
    val pictures = document.layers
        .filterIsInstance<Layer.Image>()
        .filter { it.visible && it.tone.mode == ToneMode.TINTED && it.tone.tint != null }

    if (pictures.isEmpty())
        return emptyList()

    return document.layers
        .filterIsInstance<Layer.Text>()
        .filter { it.visible }
        .flatMap { text ->
            pictures.filter { it.meets(text) }.mapNotNull { picture ->
                val tint = resolveColor(checkNotNull(picture.tone.tint), renderContext.tokens)
                val amount = picture.tone.amount.coerceIn(0, 100)
                val (overBlack, overWhite) = tintExtremes(tint, amount)
                val words = resolveColor(text.color, renderContext.tokens)
                val needed = neededContrast(text.fontSize, text.font.weight)
                val black = contrastRatio(words, overBlack)
                val white = contrastRatio(words, overWhite)

                if (black >= needed && white >= needed)
                    null
                else
                    "${text.id}: its words lie on a tinted photograph whose tint is too near their color: they have contrast ${reading(black, needed)} to 1 against the tint over black and ${reading(white, needed)} to 1 over white and need ${limitRatio(needed, 1)} to 1; use a darker or a lighter background color in this shape, so that its tint sets the words apart"
            }
        }
}

private fun ratio(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

/** [value] as the sentence writes it: one that is under what [needed] asks is never written so that it reads as enough. */
private fun reading(value: Double, needed: Double): String = if (value < needed) missedRatio(value, needed, 1) else ratio(value)

/** Whether the box of this picture and the box of [text], turned as the text is, share any area. */
private fun Layer.Image.meets(text: Layer.Text): Boolean {
    val box = turnedAbout(layerBox(text), text)

    return x < box.x + box.width && box.x < x + width && y < box.y + box.height && box.y < y + height
}
