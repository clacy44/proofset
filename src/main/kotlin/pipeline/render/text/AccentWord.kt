package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.RenderContext
import java.awt.Color

private val wordPattern = Regex("""\S+""")

/**
 * The characters of the first or the last word of [text] (a word is what lies between white space), or null for a line
 * accent, and for a text of fewer than two words: a single word is the whole text, which an accent does not set apart.
 */
fun accentWordRange(text: String, target: AccentTarget): IntRange? {
    if (target == AccentTarget.LINE)
        return null

    val words = wordPattern.findAll(text).toList()

    if (words.size < 2)
        return null

    return if (target == AccentTarget.FIRST_WORD) words.first().range else words.last().range
}

/**
 * Whether [accent] sets a word of [text] apart: it names a word and the text has one to name. [text] is the text as it is
 * drawn, after its case transform.
 */
fun accentSetsWord(text: String, accent: TextAccent): Boolean = accentWordRange(text, accent.target) != null

/**
 * The word [accent] sets apart in [text] (as it is drawn, after its case transform), in [color], with the face of the
 * accent when the face can set the word (the script face at [SCRIPT_HEADLINE_SCALE] times the line's size): null when the
 * accent names no word. A face that is not registered, or that has
 * no glyph for a character of the word, is not used; the word then keeps the face of its line (see [accentFaceDropped]).
 */
internal fun wordRunOf(text: String, accent: TextAccent, color: Color?, renderContext: RenderContext): WordRun? {
    val range = accentWordRange(text, accent.target) ?: return null
    val ref = accent.font?.takeUnless { accentFaceDropped(text, accent, renderContext) }
    val face = ref?.let { renderContext.fonts.resolve(it, renderContext.tokens).font }
    val scale = if (ref?.family == SCRIPT_FAMILY) SCRIPT_HEADLINE_SCALE else 1.0

    return WordRun(start = range.first, end = range.last + 1, font = face, color = color, scale = scale)
}

/**
 * Whether [accent] asks for a face for its word that cannot set it: the family is not registered, or it has no glyph for
 * a character of the word of [text]. The word is then drawn in the face of its line, and the build records the mend
 * (ACCENT_FACE_DROPPED).
 */
fun accentFaceDropped(text: String, accent: TextAccent, renderContext: RenderContext): Boolean {
    val face = accent.font ?: return false
    val range = accentWordRange(text, accent.target) ?: return false
    val resolved = renderContext.fonts.resolve(face, renderContext.tokens)

    return resolved.fallback || resolved.font.canDisplayUpTo(text.substring(range.first, range.last + 1)) != -1
}
