package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.render.RenderContext
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.floor

/** Fractional metrics and antialiasing, as the renderer draws; shared so measuring and drawing agree to the pixel. */
internal val textRenderContext = FontRenderContext(null, true, true)

private const val HEIGHT_TOLERANCE = 0.5
private const val FIT_ITERATIONS = 14

/** One broken line: the JDK layout to draw, and its width without the trailing space the line breaker lets hang. */
class TextLine(
    val layout: TextLayout,
    val width: Double
)

/**
 * The text broken into lines at one size. [wordTooWide] is true when a word is wider than the line (words are never
 * split).
 */
class LaidOutText(
    val lines: List<TextLine>,
    val size: Double,
    val wordTooWide: Boolean
) {

    val widest: Double get() = lines.maxOfOrNull { it.width } ?: 0.0
}

/** What a text needs in a column, for layout engines: no glyphs are kept. */
data class TextExtent(
    val lines: Int,
    val width: Double,
    val height: Double
)

/**
 * The font as the layout uses it: [size] in px, kerning and ligatures on (Java2D applies neither by default) and
 * [letterSpacing] in em as tracking.
 */
fun styledFont(font: Font, size: Double, letterSpacing: Double = 0.0): Font = font.deriveFont(
    mapOf(
        TextAttribute.SIZE to size.toFloat(),
        TextAttribute.KERNING to TextAttribute.KERNING_ON,
        TextAttribute.LIGATURES to TextAttribute.LIGATURES_ON,
        TextAttribute.TRACKING to letterSpacing.toFloat()
    )
)

/**
 * Breaks [text] ("\n" forces a break) into lines no wider than [maxWidth] at [size] px, or null when a word is wider
 * than the column or more than [maxLines] lines are needed. Words are never split.
 */
fun layoutText(
    text: String,
    font: Font,
    size: Double,
    maxWidth: Double,
    letterSpacing: Double = 0.0,
    maxLines: Int? = null,
    locale: Locale = Locale.ROOT
): LaidOutText? {
    val laid = breakLines(text, font, size, maxWidth, letterSpacing, locale)
    return laid.takeIf { !it.wordTooWide && (maxLines == null || it.lines.size <= maxLines) }
}

/**
 * The largest size from [maxSize] down to [minSize] at which [text] wraps within [maxLines] lines of [width] and, when
 * [height] is given, fits it at [lineHeight]; null when even [minSize] does not fit (the text is never clipped, so the
 * caller decides what to do).
 */
fun fitText(
    text: String,
    font: Font,
    maxSize: Double,
    minSize: Double,
    width: Double,
    maxLines: Int?,
    height: Double? = null,
    lineHeight: Double = 1.15,
    letterSpacing: Double = 0.0,
    locale: Locale = Locale.ROOT
): LaidOutText? {
    fun at(size: Double): LaidOutText? {
        val laid = layoutText(
            text = text,
            font = font,
            size = size,
            maxWidth = width,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            locale = locale
        )

        return laid?.takeIf { height == null || it.lines.size * size * lineHeight <= height + HEIGHT_TOLERANCE }
    }

    val high = maxOf(maxSize, minSize)
    at(high)?.let { return it }
    var fits = at(minSize) ?: return null

    var low = minSize
    var upper = high
    repeat(FIT_ITERATIONS) {
        val mid = floor((low + upper) / 2 * 100) / 100 // whole hundredths: stable sizes, no jitter
        val laid = at(mid)

        if (laid != null) {
            fits = laid
            low = mid
        } else
            upper = mid
    }

    return fits
}

/** Applies [transform]; uppercase follows the locale's rules (Turkish dotted I, German sharp s). */
fun applyTransform(text: String, transform: TextTransform, locale: Locale): String =
    if (transform == TextTransform.UPPERCASE) text.uppercase(locale) else text

/**
 * How much room [text] takes in a column [width] px wide at [size] px, or null when a word is wider than the column or
 * more than [maxLines] lines are needed. Height is lines x size x [lineHeight].
 */
fun measureText(
    text: String,
    fontRef: FontRef,
    size: Double,
    width: Double,
    renderContext: RenderContext,
    lineHeight: Double = 1.15,
    letterSpacing: Double = 0.0,
    maxLines: Int? = null,
    transform: TextTransform = TextTransform.NONE
): TextExtent? {
    val font = renderContext.fonts.resolve(fontRef, renderContext.tokens).font
    val transformed = applyTransform(text, transform, renderContext.locale)
    val candidate = layoutText(
        text = transformed,
        font = font,
        size = size,
        maxWidth = width,
        letterSpacing = letterSpacing,
        maxLines = maxLines,
        locale = renderContext.locale
    )
    val laid = candidate ?: return null

    return TextExtent(laid.lines.size, laid.widest, laid.lines.size * size * lineHeight)
}

/**
 * Like [layoutText] but always answers: an over-wide word gets a line of its own, flagged in [LaidOutText.wordTooWide].
 *
 * The lines are broken here and not by LineBreakMeasurer: with kerning on, that class counts the space after a word
 * against the line width, so a word that fits a column exactly is pushed to the next line. Line-break opportunities
 * come from BreakIterator; widths are summed per segment and then checked against the real layout of each line.
 */
internal fun breakLines(
    text: String,
    font: Font,
    size: Double,
    maxWidth: Double,
    letterSpacing: Double,
    locale: Locale
): LaidOutText {
    val styled = styledFont(font, size, letterSpacing)
    val trailing = letterSpacing * size // tracking is added after every glyph, the last one included
    var tooWide = false
    val lines = mutableListOf<TextLine>()

    for (paragraph in text.split('\n')) {
        if (paragraph.isEmpty()) {
            lines += TextLine(layout = TextLayout(" ", styled, textRenderContext), width = 0.0)
            continue
        }

        val offsets = segmentOffsets(paragraph, locale)
        val segments = offsets.zipWithNext { a, b -> TextLayout(paragraph.substring(a, b), styled, textRenderContext) }
        var first = 0

        while (first < segments.size) {
            var end = first
            var used = 0.0

            // Whole segments (word and the space after it) accumulate; the last one counts without its trailing space.
            while (
                end < segments.size && (end == first || used + segments[end].visibleAdvance - trailing <= maxWidth)
            ) {
                used += segments[end].advance
                end++
            }

            var layout = TextLayout(paragraph.substring(offsets[first], offsets[end]), styled, textRenderContext)

            // The sum ignores kerning across a space; if the real line is wider, give its last word to the next line.
            while (end - first > 1 && layout.visibleAdvance - trailing > maxWidth) {
                end--
                layout = TextLayout(paragraph.substring(offsets[first], offsets[end]), styled, textRenderContext)
            }

            val width = (layout.visibleAdvance - trailing).coerceAtLeast(0.0)

            if (width > maxWidth + 0.01)
                tooWide = true

            lines += TextLine(layout, width)
            first = end
        }
    }

    return LaidOutText(lines, size, tooWide)
}

private fun segmentOffsets(paragraph: String, locale: Locale): List<Int> {
    val breaks = BreakIterator.getLineInstance(locale).also { it.setText(paragraph) }
    val offsets = mutableListOf(0)
    var next = breaks.next()

    while (next != BreakIterator.DONE) {
        offsets += next
        next = breaks.next()
    }

    if (offsets.last() != paragraph.length)
        offsets += paragraph.length

    return offsets
}
