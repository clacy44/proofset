package io.github.clacy44.creative.pipeline.template

/**
 * The limits of the interface's copy fields, in characters; the guarantee sets the widest letters it can at each of
 * them.
 */
const val HEADLINE_LIMIT = 40
const val SUBHEADLINE_LIMIT = 80
const val BUTTON_LIMIT = 18
const val EYEBROW_LIMIT = 30

/**
 * [length] characters of words of [wordLength] wide letters: with [capitals] each word starts with a capital M, W, O,
 * Q, D or H and continues in the widest lowercase letters (m, w, o, u, d, n, h); without, every letter is a capital M
 * or W.
 */
internal fun wideWords(length: Int, wordLength: Int, capitals: Boolean): String {
    val lower = "mwoudnhm"
    val caps = "MWOQDH"
    val words = generateSequence(0) { it + 1 }.map { w ->
        if (capitals) {
            val rest = (1 until wordLength).map { lower[(w + it) % lower.length] }.joinToString("")
            caps[w % caps.length] + rest
        } else {
            (0 until wordLength).map { if ((w + it) % 2 == 0) 'M' else 'W' }.joinToString("")
        }
    }

    return words.take(length).joinToString(" ").take(length).trimEnd()
}

/**
 * [content] with its headline, subheadline, button label and eyebrow set to the limits of the interface in the widest
 * letters of ordinary words ([capitals] true) or in nothing but capital M and W. The legal line, the badge and the hero
 * are left as they are.
 */
internal fun limitCopy(content: CreativeContent, capitals: Boolean = true): CreativeContent = content.copy(
    headline = wideWords(length = HEADLINE_LIMIT, wordLength = 6, capitals = capitals),
    subheadline = wideWords(length = SUBHEADLINE_LIMIT, wordLength = 7, capitals = capitals),
    cta = wideWords(length = BUTTON_LIMIT, wordLength = 8, capitals = capitals),
    eyebrow = wideWords(length = EYEBROW_LIMIT, wordLength = 8, capitals = capitals)
)
