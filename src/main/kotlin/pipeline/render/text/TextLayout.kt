package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.draw.accentLineIndex
import io.github.clacy44.creative.pipeline.render.draw.plateInsetEm
import io.github.clacy44.creative.pipeline.render.draw.plateLineOf
import io.github.clacy44.creative.pipeline.render.draw.textHeightOf
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.text.AttributedString
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Fractional metrics and antialiasing, as the renderer draws; shared so measuring and drawing agree to the pixel. */
internal val textRenderContext = FontRenderContext(null, true, true)

private const val HEIGHT_TOLERANCE = 0.5
private const val FIT_ITERATIONS = 14

/** One broken line: the JDK layout to draw, and its width without the trailing space the line breaker lets hang. */
class TextLine private constructor(
    private val made: Lazy<TextLayout>,
    val width: Double,
    /** The offset in the text of the line's first character. */
    val start: Int,
    /** How many characters of the text the line holds (0 for the line of an empty paragraph, whose layout is a single space). */
    val length: Int
) {

    constructor(
        layout: TextLayout,
        width: Double,
        start: Int = 0,
        length: Int = layout.characterCount
    ) : this(lazyOf(layout), width, start, length)

    /** A line whose layout is made by [make] on the thread that first asks for it ([layout]). */
    constructor(width: Double, start: Int, length: Int, make: () -> TextLayout) : this(lazy(make), width, start, length)

    /** The JDK layout to draw and to measure the line's ink with. */
    val layout: TextLayout get() = made.value
}

/**
 * The text broken into lines at one size. [wordTooWide] is true when a word is wider than the line (words are never
 * split).
 */
class LaidOutText(
    val lines: List<TextLine>,
    val size: Double,
    val wordTooWide: Boolean,
    /** The room, in em, that the text was broken as if the column were narrower by on both sides (a plate's pad); 0 where no plate shows. */
    val inset: Double = 0.0,
    /** True where a word of the text is set in a face of its own: its ink may reach past the line's box, so the lines are kept apart by their ink ([lineLeads]). */
    val accentFace: Boolean = false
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
 * than the column or more than [maxLines] lines are needed. Words are never split. A [run] is a word set in its own
 * face and color; it is part of the line it falls on.
 */
fun layoutText(
    text: String,
    font: Font,
    size: Double,
    maxWidth: Double,
    letterSpacing: Double = 0.0,
    maxLines: Int? = null,
    locale: Locale = Locale.ROOT,
    run: WordRun? = null,
    insetEm: Double = 0.0,
    lineAccent: AccentLine? = null,
    memo: TextMemo? = null
): LaidOutText? {
    if (memo == null)
        return laidOut(text, font, size, maxWidth, letterSpacing, maxLines, locale, run, insetEm, lineAccent)

    val key = LayoutKey(text, FontKey(font), size, maxWidth, letterSpacing, maxLines, locale, run?.key(), insetEm, lineAccent)
    memo.breaksOf(key)?.let { return it.value?.let { breaks -> laidFrom(breaks, text, font, letterSpacing, run) } }

    val laid = laidOut(text, font, size, maxWidth, letterSpacing, maxLines, locale, run, insetEm, lineAccent)
    memo.keep(key, laid?.toBreaks())

    return laid
}

/**
 * A new [LaidOutText] from remembered [breaks] of [text]: every line makes its layout, on the thread that asks for it, from the arguments
 * [breakLines] uses for a line, so that what is drawn and measured is what the lines had when they were broken. Nothing of the JDK is
 * shared with the thread that broke them.
 */
private fun laidFrom(breaks: LineBreaks, text: String, font: Font, letterSpacing: Double, run: WordRun?): LaidOutText {
    val styled by lazy { styledFont(font, breaks.size, letterSpacing) }
    val lines = breaks.lines.map { line ->
        TextLine(line.width, line.start, line.length) {
            if (line.length == 0)
                TextLayout(" ", styled, textRenderContext)
            else
                layoutPiece(text.substring(line.start, line.start + line.length), line.start, styled, run, breaks.size, letterSpacing)
        }
    }

    return LaidOutText(lines, breaks.size, breaks.wordTooWide, breaks.inset, run?.font != null)
}

private fun laidOut(
    text: String,
    font: Font,
    size: Double,
    maxWidth: Double,
    letterSpacing: Double,
    maxLines: Int?,
    locale: Locale,
    run: WordRun?,
    insetEm: Double,
    lineAccent: AccentLine?
): LaidOutText? {
    val inset = breakLines(text, font, size, maxWidth - 2 * insetEm * size, letterSpacing, locale, run)
    // A line accent that shows no line (a text of one line) has no plate, so the column keeps its whole width.
    val shown = insetEm == 0.0 || lineAccent == null || accentLineIndex(inset.lines.map { it.width }, lineAccent) != null
    val laid = if (shown) LaidOutText(inset.lines, inset.size, inset.wordTooWide, insetEm, inset.accentFace) else breakLines(text, font, size, maxWidth, letterSpacing, locale, run)
    return laid.takeIf { !it.wordTooWide && (maxLines == null || it.lines.size <= maxLines) }
}

/**
 * The largest size from [maxSize] down to [minSize] at which [text] wraps within [maxLines] lines of [width] and, when
 * [height] is given, fits it at [lineHeight] with its lines standing as [align] sets them ([textHeightOf]); null when even [minSize] does not fit (the text is never clipped, so the
 * caller decides what to do). A [run] is a word set in its own face and color.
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
    locale: Locale = Locale.ROOT,
    run: WordRun? = null,
    insetEm: Double = 0.0,
    lineAccent: AccentLine? = null,
    memo: TextMemo? = null,
    align: HAlign = HAlign.LEFT
): LaidOutText? {
    fun at(size: Double): LaidOutText? {
        val laid = layoutText(
            text = text,
            font = font,
            size = size,
            maxWidth = width,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            locale = locale,
            run = run,
            insetEm = insetEm,
            lineAccent = lineAccent,
            memo = memo
        )

        return laid?.takeIf { height == null || textHeightOf(it, lineHeight, align) <= height + HEIGHT_TOLERANCE }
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
 * more than [maxLines] lines are needed. Height is lines x size x [lineHeight] and what a line of a word in another face needs to keep clear of the line above ([textHeightOf]), the lines standing as [align] sets them. An [accent] that sets a word apart is
 * laid out as the drawer lays it out (the same [wordRunOf], the same line breaker), so a word in another face counts at
 * its own width.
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
    transform: TextTransform = TextTransform.NONE,
    accent: TextAccent? = null,
    align: HAlign = HAlign.LEFT
): TextExtent? {
    val font = renderContext.fonts.resolve(fontRef, renderContext.tokens).font
    val transformed = applyTransform(text, transform, renderContext.locale)
    val run = accent?.let { wordRunOf(transformed, it, null, renderContext) }
    val insetEm = plateInsetEm(accent)
    val lineAccent = plateLineOf(accent)

    fun measured(): TextExtent? {
        val laid = layoutText(
            text = transformed,
            font = font,
            size = size,
            maxWidth = width,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            locale = renderContext.locale,
            run = run,
            insetEm = insetEm,
            lineAccent = lineAccent
        ) ?: return null

        return TextExtent(laid.lines.size, laid.widest + 2 * laid.inset * size, textHeightOf(laid, lineHeight, align))
    }

    val memo = renderContext.fonts.textMemo ?: return measured()
    val layoutKey = LayoutKey(
        transformed, FontKey(font), size, width, letterSpacing, maxLines, renderContext.locale, run?.key(), insetEm, lineAccent
    )
    val key = ExtentKey(layoutKey, lineHeight, align)

    return memo.extent(key) { measured() }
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
    locale: Locale,
    run: WordRun? = null
): LaidOutText {
    val styled = styledFont(font, size, letterSpacing)
    val trailing = letterSpacing * size // tracking is added after every glyph, the last one included
    var tooWide = false
    val lines = mutableListOf<TextLine>()
    var base = 0

    for (paragraph in text.split('\n')) {
        val at = base
        base += paragraph.length + 1

        if (paragraph.isEmpty()) {
            lines += TextLine(layout = TextLayout(" ", styled, textRenderContext), width = 0.0, start = at, length = 0)
            continue
        }

        fun layoutOf(from: Int, to: Int) = layoutPiece(paragraph.substring(from, to), at + from, styled, run, size, letterSpacing)

        val offsets = segmentOffsets(paragraph, locale)
        val segments = offsets.zipWithNext { a, b -> layoutOf(a, b) }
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

            var layout = layoutOf(offsets[first], offsets[end])

            // The sum ignores kerning across a space; if the real line is wider, give its last word to the next line.
            while (end - first > 1 && layout.visibleAdvance - trailing > maxWidth) {
                end--
                layout = layoutOf(offsets[first], offsets[end])
            }

            val width = (layout.visibleAdvance - trailing).coerceAtLeast(0.0)

            if (width > maxWidth + 0.01)
                tooWide = true

            lines += TextLine(layout, width, at + offsets[first])
            first = end
        }
    }

    return LaidOutText(lines, size, tooWide, accentFace = run?.font != null)
}

/**
 * The layout of [piece], which starts at offset [at] of the text: in [styled], and, where [run] falls inside it, with the
 * run's face and color over the run's characters (an attributed string, so the word is a part of the line and not a
 * layout of its own). A piece the run does not touch is laid out as it always was.
 */
private fun layoutPiece(piece: String, at: Int, styled: Font, run: WordRun?, size: Double, letterSpacing: Double): TextLayout {
    val touched = run?.takeIf { it.start < at + piece.length && it.end > at && (it.font != null || it.color != null) }

    if (touched == null)
        return TextLayout(piece, styled, textRenderContext)

    val from = max(touched.start - at, 0)
    val to = min(touched.end - at, piece.length)
    val attributed = AttributedString(piece)
    attributed.addAttribute(TextAttribute.FONT, styled)
    touched.font?.let { attributed.addAttribute(TextAttribute.FONT, styledFont(it, size * touched.scale, letterSpacing), from, to) }
    touched.color?.let { attributed.addAttribute(TextAttribute.FOREGROUND, it, from, to) }

    return TextLayout(attributed.iterator, textRenderContext)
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
