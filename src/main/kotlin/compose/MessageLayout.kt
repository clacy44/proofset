package io.github.clacy44.creative.compose

import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.text.AttributedString

private const val MAX_LINES = 4
private const val SIZE_STEP = 4f

private val renderContext = FontRenderContext(null, true, true)

/** Raised when a message needs more than four lines even at the smallest allowed size, because text is never clipped. */
class MessageTooLongException(message: String) : Exception(message)

/** The message broken into lines at one font size, ready to draw, with the space it takes. */
class FittedMessage(val lines: List<TextLayout>) {
    /**
     * The width of the widest line as drawn; trailing spaces are left out, because the line breaker lets them hang
     * past the edge.
     */
    val width = lines.maxOf { it.visibleAdvance }

    /** The vertical space of all lines together, each counted as ascent, descent and leading. */
    val height = lines.map { it.ascent + it.descent + it.leading }.sum()
}

/**
 * Finds the largest font size, stepping down from [largestSize], at which [message] wraps into at most four lines
 * no wider than [maxWidth], and returns it laid out. Throws [MessageTooLongException] if [smallestSize] is still too big.
 */
fun fitMessage(message: String, font: Font, maxWidth: Float, largestSize: Float, smallestSize: Float): FittedMessage {
    // Steps of 4 rarely land on smallestSize itself, so it is always tried last.
    val sizes = generateSequence(largestSize) { it - SIZE_STEP }.takeWhile { it > smallestSize } + smallestSize
    return sizes.firstNotNullOfOrNull { wrap(message, font.deriveFont(it), maxWidth) }
        ?: throw MessageTooLongException("The message does not fit in $MAX_LINES lines at the smallest font size: \"$message\"")
}

/** Breaks [message] into lines with the JDK's line breaker; null when that takes too many lines or a word is too wide. */
private fun wrap(message: String, font: Font, maxWidth: Float): FittedMessage? {
    val text = AttributedString(message)
    text.addAttribute(TextAttribute.FONT, font)
    val characters = text.iterator
    val measurer = LineBreakMeasurer(characters, renderContext)
    val lines = mutableListOf<TextLayout>()
    while (measurer.position < characters.endIndex) {
        // requireNextWord = true: null means one word is wider than the line, and words are never split.
        lines += measurer.nextLayout(maxWidth, characters.endIndex, true) ?: return null
    }
    return if (lines.size <= MAX_LINES && lines.all { it.visibleAdvance <= maxWidth }) FittedMessage(lines) else null
}
