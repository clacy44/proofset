package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY

/** A panel must lie on at least this many cells of the artboard to count as a device: a speck is not a design. */
internal const val MIN_DEVICE_CELLS = 4

/**
 * True when [panel] is a device of [layout]: a shape that holds room in the design as the picture and the words do. It
 * is not a texture mark and not a line, it hides what is under it (it is at least [MIN_COVER_OPACITY] opaque), it lies
 * on at least [MIN_DEVICE_CELLS] cells of the artboard, and it is not the ground of the words, which is a rect or
 * rounded panel at full opacity, not in the secondary color, that holds the whole of the text area and that the fill
 * moves with the words.
 */
internal fun isDevice(panel: Panel, layout: ShapeLayout): Boolean {
    val shapedAsGround = panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED
    val ground = shapedAsGround && panel.opacity == MAX_OPACITY && panel.color != Role.SECONDARY && panel.area.holdsAll(layout.text.area)

    return !panel.shape.isMark &&
        !panel.shape.isLine &&
        panel.opacity >= MIN_COVER_OPACITY &&
        panel.area.visibleCells() >= MIN_DEVICE_CELLS &&
        !ground
}

/**
 * The areas of [layout] that hold something of their own: those of [areasOf] and the area of every device
 * ([isDevice]). The fill grows nothing over one of these and counts the cells under them as held, so a shape with
 * devices in it is not taken for a bare one.
 */
internal fun occupiedAreas(layout: ShapeLayout): List<Area> = buildList {
    addAll(areasOf(layout))
    layout.panels.filter { isDevice(it, layout) }.mapTo(this) { it.area }
}
