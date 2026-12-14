package io.github.clacy44.creative.studio.font.inspect

/** What a font file says of itself in its own tables: the family it belongs to, its weight, and whether it is italic. */
data class FontFace(
    val family: String,
    val weight: Int,
    val italic: Boolean
)
