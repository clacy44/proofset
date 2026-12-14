package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.Serializable

/** An added font as the API lists it: its record and whether its file can be used. */
@Serializable
data class AddedFontView(
    val id: String,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val sha256: String,
    val bytes: Int,
    val addedAt: String,
    val rightsConfirmed: Boolean,
    val state: FontState
)

/** [font] with its [state]. */
fun viewOf(font: AddedFont, state: FontState) = AddedFontView(
    id = font.id,
    family = font.family,
    weight = font.weight,
    italic = font.italic,
    sha256 = font.sha256,
    bytes = font.bytes,
    addedAt = font.addedAt,
    rightsConfirmed = font.rightsConfirmed,
    state = state
)
