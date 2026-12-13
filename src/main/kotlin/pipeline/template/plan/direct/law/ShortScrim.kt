package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS

/** The depths, in cells, the fade of a shortened scrim is tried at, the deepest first: one cell solid and one fading, or the one cell. */
internal val SHORT_SCRIM_FADE_CELLS: List<Int> = listOf(2, 1)

/** The fade shapes: the ground's color solid at the named edge and clear at the opposite one. */
private val scrimShapes = setOf(PanelShape.FADE_FROM_TOP, PanelShape.FADE_FROM_BOTTOM, PanelShape.FADE_FROM_LEFT, PanelShape.FADE_FROM_RIGHT)

/**
 * This layout, whose photograph is over the whole artboard under a scrim (one fade, drawn over the picture, of the ground's color), with the scrim shortened: the solid half of the
 * scrim, which holds the words, stays as a plain panel of the ground, and the fade that went on to the scrim's far end is [fadeCells] cells deep beyond it (one of [SHORT_SCRIM_FADE_CELLS]), so that the
 * scrim ends just past the words and the photograph below stays clear for a product. The words' areas are not touched. Null when the layout has not exactly one such scrim, is
 * not a photograph over the whole artboard, has no room for one more panel, or the solid half of the scrim is under a cell.
 */
internal fun ShapeLayout.withShortScrim(fadeCells: Int): ShapeLayout? {
    val scrims = panels.filter { it.shape in scrimShapes }
    val scrim = scrims.singleOrNull() ?: return null

    if (!scrim.overPicture || scrim.opacity != MAX_OPACITY || panels.size >= MAX_PANELS || picture?.area != wholeArtboard)
        return null

    val area = scrim.area
    val upright = scrim.shape == PanelShape.FADE_FROM_TOP || scrim.shape == PanelShape.FADE_FROM_BOTTOM
    val solid = (if (upright) area.h else area.w) / 2

    if (solid < 1)
        return null

    val (plain, fade) = when (scrim.shape) {
        PanelShape.FADE_FROM_TOP -> Area(area.x, area.y, area.w, solid) to Area(area.x, area.y + solid, area.w, fadeCells)
        PanelShape.FADE_FROM_BOTTOM -> Area(area.x, area.y + area.h - solid, area.w, solid) to Area(area.x, area.y + area.h - solid - fadeCells, area.w, fadeCells)
        PanelShape.FADE_FROM_LEFT -> Area(area.x, area.y, solid, area.h) to Area(area.x + solid, area.y, fadeCells, area.h)
        else -> Area(area.x + area.w - solid, area.y, solid, area.h) to Area(area.x + area.w - solid - fadeCells, area.y, fadeCells, area.h)
    }

    val at = panels.indexOf(scrim)
    val shorter = listOf(Panel(PanelShape.RECT, plain, scrim.color, MAX_OPACITY, true), Panel(scrim.shape, fade, scrim.color, MAX_OPACITY, true))

    return copy(panels = panels.take(at) + shorter + panels.drop(at + 1))
}
