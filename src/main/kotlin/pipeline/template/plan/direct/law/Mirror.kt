package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID

/** This area with its rows mirrored: y' = 12 - y - h. */
internal fun Area.flippedRows(): Area = copy(y = GRID - y - h)

/** This area with its columns mirrored: x' = 12 - x - w. */
internal fun Area.flippedColumns(): Area = copy(x = GRID - x - w)

private fun PanelShape.flippedRows(): PanelShape = when (this) {
    PanelShape.FADE_FROM_TOP -> PanelShape.FADE_FROM_BOTTOM
    PanelShape.FADE_FROM_BOTTOM -> PanelShape.FADE_FROM_TOP
    else -> this
}

private fun PanelShape.flippedColumns(): PanelShape = when (this) {
    PanelShape.FADE_FROM_LEFT -> PanelShape.FADE_FROM_RIGHT
    PanelShape.FADE_FROM_RIGHT -> PanelShape.FADE_FROM_LEFT
    else -> this
}

private fun TextValign.flippedRows(): TextValign = when (this) {
    TextValign.TOP -> TextValign.BOTTOM
    TextValign.BOTTOM -> TextValign.TOP
    TextValign.MIDDLE -> this
}

private fun LogoCorner.flippedRows(): LogoCorner = when (this) {
    LogoCorner.TOP_LEFT -> LogoCorner.BOTTOM_LEFT
    LogoCorner.TOP -> LogoCorner.BOTTOM
    LogoCorner.TOP_RIGHT -> LogoCorner.BOTTOM_RIGHT
    LogoCorner.BOTTOM_LEFT -> LogoCorner.TOP_LEFT
    LogoCorner.BOTTOM -> LogoCorner.TOP
    LogoCorner.BOTTOM_RIGHT -> LogoCorner.TOP_RIGHT
}

private fun LogoCorner.flippedColumns(): LogoCorner = when (this) {
    LogoCorner.TOP_LEFT -> LogoCorner.TOP_RIGHT
    LogoCorner.TOP_RIGHT -> LogoCorner.TOP_LEFT
    LogoCorner.BOTTOM_LEFT -> LogoCorner.BOTTOM_RIGHT
    LogoCorner.BOTTOM_RIGHT -> LogoCorner.BOTTOM_LEFT
    LogoCorner.TOP, LogoCorner.BOTTOM -> this
}

/**
 * This layout turned by [placement]: every area mirrored in rows when the photograph is at the bottom and in columns when
 * it is at the start, the fades that stand at an edge turned to the opposite edge, and the logo moved to the mirrored
 * corner. The legal line stays with the words, at their foot under the button where the rows are mirrored (see
 * [withLegalAtFoot]), and the words that hug an edge of their area hug the opposite edge. The seam and the riders follow the
 * window, so they are not changed.
 */
internal fun ShapeLayout.mirrored(placement: Placement): ShapeLayout {
    var turned = this

    if (placement.flipRows) {
        turned = turned.mapAreas({ it.flippedRows() }, { it.flippedRows() }, { it.flippedRows() })
        turned = turned.copy(text = turned.text.copy(valign = turned.text.valign.flippedRows()))
        turned = turned.withLegalAtFoot()
    }

    if (placement.flipColumns)
        turned = turned.mapAreas({ it.flippedColumns() }, { it.flippedColumns() }, { it.flippedColumns() })

    return turned
}

/**
 * This layout, whose rows were just mirrored, with its legal line at the foot of the words. Mirrored, the legal line is the
 * first row of the frame, above the eyebrow; it belongs under the button, as every layout with the photograph on top draws it. The
 * words and an own button of the rows above the photograph move up by the legal line's height and the legal line takes the rows
 * they leave at the foot. For a full photograph (the picture over the whole artboard) the words stand on the solid half of the scrim at the head of the frame, which stands in
 * the window's place: the legal line follows the button on that ground, as long as it stays inside it. A layout whose legal line is not at the head of the frame, or has no window or
 * no scrim to stand on, is returned as it is.
 */
private fun ShapeLayout.withLegalAtFoot(): ShapeLayout {
    val window = picture?.area ?: return this
    val head = legal.area

    if (head.y != 0)
        return this

    val ground = if (window == wholeArtboard) solidGroundEnd() ?: return this else window.y
    val above = listOfNotNull(text.area, button.area).filter { it.y >= head.h && it.y + it.h <= ground }

    if (above.isEmpty())
        return this

    val foot = above.maxOf { it.y + it.h }
    fun raised(area: Area): Area = if (area in above) area.copy(y = area.y - head.h) else area

    return copy(
        text = text.copy(area = raised(text.area)),
        button = button.copy(area = button.area?.let(::raised)),
        legal = LegalBlock(head.copy(y = foot - head.h))
    )
}

/** The row where the solid half of the scrim at the head of the frame ends, which the words of a full photograph stand on; null when the layout has no such scrim. */
private fun ShapeLayout.solidGroundEnd(): Int? = panels.firstOrNull { it.shape == PanelShape.FADE_FROM_TOP && it.overPicture }?.let { it.area.y + it.area.h / 2 }

private fun ShapeLayout.mapAreas(
    area: (Area) -> Area,
    shape: (PanelShape) -> PanelShape,
    corner: (LogoCorner) -> LogoCorner
): ShapeLayout = copy(
    panels = panels.map { it.copy(shape = shape(it.shape), area = area(it.area)) },
    picture = picture?.let { it.copy(area = area(it.area)) },
    text = text.copy(area = area(text.area)),
    button = button.copy(area = button.area?.let(area)),
    legal = LegalBlock(area(legal.area)),
    logo = logo.copy(place = corner(logo.place)),
    badge = badge?.let { it.copy(area = area(it.area)) }
)
