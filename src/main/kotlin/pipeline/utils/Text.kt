package io.github.clacy44.creative.pipeline.utils

private val whiteSpaceRun = Regex("\\s+")

/**
 * This text with each run of white space as one space and none at either end: one line, so that it cannot add a line to
 * a request or a message.
 */
internal fun String.onOneLine(): String = replace(whiteSpaceRun, " ").trim()
