package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box

/**
 * The part of [box], a text column, that a [logo] overlapping it sideways leaves to the words, with [gap] px kept clear of the logo: the
 * part under the logo when the logo stands at the head of the column, and, where no room is left under it (the story's photograph at the foot
 * turns the logo to the foot, inside the safe rows), the part above it, so that the column ends above the logo instead of leaving the safe
 * area. Null when neither part has any height.
 */
internal fun columnClearOfLogo(box: Box, logo: Box, gap: Double): Box? {
    val below = Box(x = box.x, y = logo.y + logo.height + gap, width = box.width, height = box.y + box.height - (logo.y + logo.height + gap))

    if (below.height > 0.0)
        return below

    val above = Box(x = box.x, y = box.y, width = box.width, height = logo.y - gap - box.y)

    return above.takeIf { it.height > 0.0 && logo.y > box.y }
}
