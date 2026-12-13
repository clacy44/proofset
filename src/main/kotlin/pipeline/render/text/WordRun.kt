package io.github.clacy44.creative.pipeline.render.text

import java.awt.Color
import java.awt.Font

/**
 * One word of a text that is set apart from the rest: the characters from [start] up to [end] (offsets in the text that
 * is broken into lines) are set in [font] when it is not null, and drawn in [color] when that is not null. The word is
 * part of the line it falls on; its width counts in the line, so measuring and drawing agree (TextLayout.kt). The word
 * is set at [scale] times the size of its line: the one place that decides the size of a word set apart.
 */
class WordRun(
    val start: Int,
    val end: Int,
    val font: Font?,
    val color: Color?,
    val scale: Double = 1.0
)
