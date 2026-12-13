package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * The headline [layer] with its accent kept where the text falls on one line. A line accent colors the first, the middle or the last of the lines that have words, and the renderer draws a text of one line in one
 * color (`accentLineIndex`), so a headline that collapses to one line at a wide size lost the accent it had at every size that sets it on two. Here the first line becomes the first word and the last line the last
 * word: the accent stays on the same words whatever the line count. Only in a directed template, only where the accent is a color alone (a second face or a script word would change the width of the line that was fitted), and
 * not for the middle line, which has no word to stand for it, and not for an accent on a plate: a word on a plate narrows the line by the plate's inset, so a headline fitted on one line at the column's full width would be drawn smaller or overflow
 * (the smaller change of the two ways to keep the fit: the plated accent stays as it was drawn, in one color). The layer comes back as it was where it has two lines or more, no accent, or [BuildOptions.accentOnOneLine] is off.
 * Where it is moved the origin says so ([LayoutBuilder.accentNote]).
 */
internal fun LayoutBuilder.accentKeptOnOneLine(layer: Layer.Text): Layer.Text {
    val accent = layer.accent ?: return layer

    if (!options.accentOnOneLine || !template.directed || accent.target != AccentTarget.LINE || accent.font != null || accent.plate != null)
        return layer

    val word = when (accent.line) {
        AccentLine.FIRST -> AccentTarget.FIRST_WORD
        AccentLine.LAST -> AccentTarget.LAST_WORD
        AccentLine.MIDDLE -> return layer
    }

    val lines = measureLayer(layer, renderContext).text?.lines ?: return layer

    if (lines >= 2)
        return layer

    val place = if (word == AccentTarget.LAST_WORD) "last" else "first"
    accentNote = "The ${aspectClassOf(format).word} sets the headline on one line, so its accent stands on the $place word, not on the $place line."

    return layer.copy(accent = accent.copy(target = word))
}
