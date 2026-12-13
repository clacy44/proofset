package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot

/**
 * Brings each panel of marks (the small shapes of a mark, see [isMarkSlot], whose slots share one "panel-N-" prefix) clear
 * of the words: where a small shape of the panel meets the box of a text or a button of the creative grown by [CLEARANCE]
 * of the artboard's shorter side, the whole panel is moved as one piece along one axis by the shortest move of at most
 * [MARK_MOVE_LIMIT] clearances that leaves every small shape of it clear of every one of those boxes ([smallestMove]); the
 * pattern keeps its parts and its spacing. A move must not set a part on the logo, its plate, the badge or, for a mark
 * drawn after the Product, within [PRODUCT_EDGE_BAND] of it ([dropMarksOnProduct]). It may take a part past the edge of the
 * artboard: no check of a document looks at the extent of a shape, and the picture is cut to the artboard. Where no move
 * clears the panel, the small shapes that meet a box are taken out. A mark's keep-out is worked out on the plan's grid
 * (markShapes), where an area beside the words shares no cell with them yet may touch them, and the layout places the words
 * in pixels at the size it builds: a mark in the next cell stands against the box of the words, and the glyphs of a line
 * reach past the box of their layer by a hair. A mark never lies under words or within their clearance, so that the ground
 * under a line of words stays calm. What is taken out is decoration, as a device of a banner is ([dropBannerDevices]): it is
 * not recorded in the origin's list of what was left out, and what remains never decides whether a layout builds.
 */
internal fun LayoutBuilder.dropMarksOnWords() {
    val room = CLEARANCE * frame.u
    val words = layers
        .filter { it.visible && (it is Layer.Text || it is Layer.Cta) }
        .map {
            val turned = turnedAbout(layerBox(it), it)

            Box(
                x = turned.x - room,
                y = turned.y - room,
                width = turned.width + 2 * room,
                height = turned.height + 2 * room
            )
        }
    val panels = layers.withIndex()
        .mapNotNull { (index, layer) -> if (layer is Layer.Shape && isMarkSlot(layer.slot)) IndexedValue(index, layer) else null }
        .groupBy { it.value.slot?.substringBeforeLast("-m") }
    val aside = layers.mapNotNull { layer ->
        val box = Box(layer.x, layer.y, layer.width, layer.height)

        when {
            layer is Layer.Logo -> box
            layer is Layer.Badge -> turned(box, layer.rotation)
            layer is Layer.Shape && layer.slot == "logo-plate" -> box
            else -> null
        }
    }
    val product = layers.withIndex().firstOrNull { (_, layer) -> layer is Layer.Image && layer.slot == "product" }
    val gone = mutableSetOf<Int>()

    for (parts in panels.values) {
        if (parts.none { part -> words.any { meets(part.value, it) } })
            continue

        val move = smallestMove(
            parts = parts.map { Box(it.value.x, it.value.y, it.value.width, it.value.height) },
            words = words,
            limit = MARK_MOVE_LIMIT * room
        ) { dx, dy -> parts.all { clearAfter(it, dx, dy, words + aside, product) } }

        for (part in parts)
            if (move != null)
                layers[part.index] = part.value.copy(x = part.value.x + move.first, y = part.value.y + move.second)
            else if (words.any { meets(part.value, it) })
                gone += part.index
    }

    gone.sortedDescending().forEach { layers.removeAt(it) }
}

/**
 * Whether [part] (a small shape and its place in the layers) moved by [dx] and [dy] is clear of [boxes], the boxes of the
 * words and of what a mark keeps clear of (the logo, its plate and the badge), and, when the mark is drawn after the
 * [product], of the Product grown by [PRODUCT_EDGE_BAND] of the artboard's width.
 */
private fun LayoutBuilder.clearAfter(
    part: IndexedValue<Layer.Shape>,
    dx: Double,
    dy: Double,
    boxes: List<Box>,
    product: IndexedValue<Layer>?
): Boolean {
    val moved = part.value.copy(x = part.value.x + dx, y = part.value.y + dy)

    val onProduct =
        product != null &&
        part.index > product.index &&
        Box(moved.x, moved.y, moved.width, moved.height).overlaps(Box(product.value.x, product.value.y, product.value.width, product.value.height), PRODUCT_EDGE_BAND * frame.width)

    return !onProduct && boxes.none { meets(moved, it) }
}
