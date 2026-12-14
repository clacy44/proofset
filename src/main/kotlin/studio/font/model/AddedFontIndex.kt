package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.Serializable

/** The fonts of one scope, in the order they were added: the content of its fonts.json. */
@Serializable
data class AddedFontIndex(val fonts: List<AddedFont> = emptyList())
