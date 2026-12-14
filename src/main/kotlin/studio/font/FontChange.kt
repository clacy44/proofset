package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.studio.font.model.AddedFont
import io.github.clacy44.creative.studio.font.model.FontScope

/**
 * The removal of [removed] from [scope], or its addition, as a question of drawing: the fonts a brand kit draws with
 * [before] the change and [after] it.
 */
class FontChange(
    val scope: FontScope,
    val removed: AddedFont,
    val before: (brandId: String) -> FontRegistry,
    val after: (brandId: String) -> FontRegistry
)
