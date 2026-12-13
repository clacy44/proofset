package io.github.clacy44.creative.studio.design.layout

/** The sentence that precedes a person's direction in a recorded request. */
private const val DIRECTION_LEAD = "A person's direction, quoted."

/** The direction a person wrote, quoted in [prompt] after its lead sentence, or null when the request has none. */
internal fun directionIn(prompt: String): String? =
    prompt.substringAfter(DIRECTION_LEAD, "").lineSequence().drop(1).firstOrNull()?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() }
