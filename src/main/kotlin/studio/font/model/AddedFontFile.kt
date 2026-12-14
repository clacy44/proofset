package io.github.clacy44.creative.studio.font.model

/** An added font's [font] record and the bytes of its file, as they were added (the digest has been checked). */
class AddedFontFile(
    val font: AddedFont,
    val bytes: ByteArray
)
