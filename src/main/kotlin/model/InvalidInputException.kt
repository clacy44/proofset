package io.github.clacy44.creative.model

/**
 * Thrown when a brief or brand kit cannot be used. It carries every problem found, so the user can fix them all at once.
 * [source] is a short noun such as "brief" or "brand kit".
 */
class InvalidInputException(val source: String, val problems: List<String>) :
    Exception((listOf(source) + problems).joinToString("\n"))
