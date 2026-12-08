package io.github.clacy44.creative.pipeline.model

/**
 * The text of a slug, the form of every id that is a folder or a file name: lower-case letters and digits in runs,
 * joined by single hyphens.
 */
internal const val SLUG = "[a-z0-9]+(?:-[a-z0-9]+)*"

/** [SLUG] as a pattern; use it with `matches`. */
internal val slugPattern = Regex(SLUG)

private val deviceNames = buildSet {
    addAll(setOf("con", "prn", "aux", "nul"))
    (1..9).mapTo(this) { "com$it" }
    (1..9).mapTo(this) { "lpt$it" }
}

/**
 * True for CON, PRN, AUX, NUL, COM1-9 and LPT1-9, with or without an extension, in any case: Windows cannot create
 * them.
 */
internal fun isWindowsDeviceName(name: String): Boolean = name.substringBefore('.').lowercase() in deviceNames
