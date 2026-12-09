package io.github.clacy44.creative.pipeline.template

import kotlin.math.abs

/** Thrown for a length expression that does not follow the grammar; a template with one fails to load. */
class LengthException(message: String) : IllegalArgumentException(message)

enum class LengthUnit { W, H, U, PX }

/**
 * The largest a term of a length may be before the template check refuses it, in the term's own unit. The built-in
 * templates reach 1.6 of w, 1.16 of h, 1.25 of u and 84 px; these are about three times that for w, h and u and 24
 * times it for px (half the longest artboard side).
 */
const val MAX_RELATIVE_TERM = 5.0
const val MAX_PIXEL_TERM = 2048.0

/** One signed term of a length: [value] times a unit, such as -0.02u. */
data class LengthTerm(
    val value: Double,
    val unit: LengthUnit
)

/** A parsed length expression: the sum of its signed [terms]. */
data class Length(val terms: List<LengthTerm>) {
    /** The length in artboard pixels: w and h are the artboard's width and height, u the shorter side, px itself. */
    fun evaluate(width: Double, height: Double): Double {
        val u = minOf(width, height)

        return terms.sumOf {
            it.value * when (it.unit) {
                LengthUnit.W -> width
                LengthUnit.H -> height
                LengthUnit.U -> u
                LengthUnit.PX -> 1.0
            }
        }
    }
}

// term := number unit, number := -?\d+(\.\d+)?, unit := w | h | u | px; the sign sits against the digits, spaces
// separate tokens.
private val termPattern = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(px|w|h|u)")

/**
 * Parses `expr := term (("+" | "-") term)*` (C.3), for example "0.62w - 0.02u". Spaces are allowed between tokens.
 * Anything else, including an empty text or a unit other than w, h, u and px, throws [LengthException].
 */
fun parseLength(text: String): Length {
    val source = text.trim()

    if (source.isEmpty())
        throw LengthException("a length must not be empty")

    val terms = mutableListOf<LengthTerm>()
    var pos = 0
    var sign = 1.0
    var first = true

    while (true) {
        if (!first) {
            // Between terms: an operator, then optional spaces.
            while (pos < source.length && source[pos] == ' ')
                pos++

            if (pos >= source.length)
                break

            sign = when (source[pos]) {
                '+' -> 1.0
                '-' -> -1.0
                else -> throw bad(text, "expected + or - at position ${pos + 1}")
            }
            pos++

            while (pos < source.length && source[pos] == ' ')
                pos++
        }

        val match = termPattern.matchAt(source, pos)
            ?: throw bad(text, "expected a number and a unit (w, h, u or px) at position ${pos + 1}")

        val unit = when (match.groupValues[2]) {
            "w" -> LengthUnit.W
            "h" -> LengthUnit.H
            "u" -> LengthUnit.U
            else -> LengthUnit.PX
        }

        val value = sign * match.groupValues[1].toDouble()

        // A text of 400 digits is a valid number to the grammar and Infinity to a Double; a template may not carry it
        // into the layout.
        if (!value.isFinite())
            throw bad(text, "the number at position ${match.range.first + 1} is not finite")

        terms += LengthTerm(value, unit)
        pos = match.range.last + 1
        first = false
    }

    return Length(terms)
}

/** Parses and evaluates in one step; see [parseLength] and [Length.evaluate]. */
fun evaluateLength(text: String, width: Double, height: Double): Double = parseLength(text).evaluate(width, height)

/**
 * The problem with a length expression as a sentence, or null when it is valid: it follows the grammar and no term is
 * beyond the bound of its unit.
 */
fun lengthProblem(text: String): String? =
    try {
        parseLength(text).terms.firstOrNull { abs(it.value) > limitOf(it.unit) }?.let {
            val far = limitOf(it.unit).toInt()
            val unit = it.unit.name.lowercase()
            "\"${shown(text)}\" is not a length: a number is further from zero than $far$unit"
        }
    } catch (e: LengthException) {
        e.message
    }

private fun limitOf(unit: LengthUnit) = if (unit == LengthUnit.PX) MAX_PIXEL_TERM else MAX_RELATIVE_TERM

/**
 * The text of a length as a message shows it: a long one is cut, so that a text of hundreds of digits does not fill a
 * sentence.
 */
private fun shown(text: String) = if (text.length > MAX_SHOWN) text.take(MAX_SHOWN) + "..." else text

private const val MAX_SHOWN = 40

private fun bad(text: String, why: String) = LengthException("\"${shown(text)}\" is not a length: $why")
