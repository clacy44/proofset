package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import java.util.Locale

/** [value] as a contrast ratio in a sentence: two decimals. */
private fun ratioWords(value: Double): String = "%.2f".format(Locale.ROOT, value)

/** The sentence that says a [device] is left out because it would lie on a photograph whose colors the build does not know. */
internal fun LayoutBuilder.photographSentence(device: String, line: Boolean): String {
    val word = aspectClassOf(format).subject
    val floor = ratioWords(DEVICE_FLOOR)
    val subject = if (line) "it" else "they"
    val kind = if (line) "a line is" else "dots are"

    return "The $word leaves out the $device: $subject would lie on the photograph, whose colors the build does not know, and $kind drawn only where $subject can be shown to reach $floor to 1."
}

/** The sentence that says a [device] is left out because it reaches only [ratio] to 1 against what it lies on. */
internal fun LayoutBuilder.lowContrastSentence(device: String, line: Boolean, ratio: Double): String {
    val word = aspectClassOf(format).subject
    val floor = ratioWords(DEVICE_FLOOR)

    return if (line)
        "The $word leaves out the $device: it is ${ratioWords(ratio)} to 1 against what it lies on, under the $floor to 1 a line needs."
    else
        "The $word leaves out the $device: they are ${ratioWords(ratio)} to 1 against what they lie on, under the $floor to 1 dots need."
}

/** The sentence that says a line is left out because the product would stand over it and cut it in pieces. */
internal fun LayoutBuilder.productSentence(device: String): String {
    val word = aspectClassOf(format).subject

    return "The $word leaves out the $device: the product would stand over it and cut it in pieces."
}
