package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.Serializable

/**
 * What an add of a font answers: the font as the list shows it, and [changed], the brand kits whose creatives are drawn
 * with another face now (empty when none are). The list itself does not carry [changed].
 */
@Serializable
data class AddedFontAnswer(
    val id: String,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val sha256: String,
    val bytes: Int,
    val addedAt: String,
    val rightsConfirmed: Boolean,
    val state: FontState,
    val changed: List<FontImpact>
)

/** [view] with the kits [changed] by it. */
fun answerOf(view: AddedFontView, changed: List<FontImpact>) = AddedFontAnswer(
    id = view.id,
    family = view.family,
    weight = view.weight,
    italic = view.italic,
    sha256 = view.sha256,
    bytes = view.bytes,
    addedAt = view.addedAt,
    rightsConfirmed = view.rightsConfirmed,
    state = view.state,
    changed = changed
)
