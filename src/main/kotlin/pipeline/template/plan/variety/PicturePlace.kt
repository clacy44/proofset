package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.concept.LARGE_PICTURE_CELLS
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsOnArtboard
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import kotlin.math.abs

/** How near, in cells, the centers of the picture and the text area are for the picture to count as full. */
private const val FULL_CENTER_DISTANCE = 1.0

/** Where the picture of a size lies against the words. */
enum class PicturePlace {
    /** The picture is above the text area. */
    TOP,

    /** The picture is below the text area. */
    BOTTOM,

    /** The picture is left of the text area. */
    LEFT,

    /** The picture is right of the text area. */
    RIGHT,

    /** The picture covers most of the artboard or lies behind the words. */
    FULL,

    /** The size has no picture. */
    NONE
}

/**
 * The place of [picture] against the text area [text]: none without a picture; full when it covers
 * [LARGE_PICTURE_CELLS] cells or more of the artboard or its center is within a cell of the text area's center on both
 * axes; else the side of the text area it lies on, the longer of the two center distances deciding.
 */
fun placeOf(picture: Picture?, text: Area): PicturePlace {
    if (picture == null)
        return PicturePlace.NONE

    val dx = picture.area.x + picture.area.w / 2.0 - (text.x + text.w / 2.0)
    val dy = picture.area.y + picture.area.h / 2.0 - (text.y + text.h / 2.0)
    val near = abs(dx) <= FULL_CENTER_DISTANCE && abs(dy) <= FULL_CENTER_DISTANCE

    return when {
        picture.area.cellsOnArtboard() >= LARGE_PICTURE_CELLS || near -> PicturePlace.FULL
        abs(dx) >= abs(dy) -> if (dx > 0) PicturePlace.RIGHT else PicturePlace.LEFT
        else -> if (dy > 0) PicturePlace.BOTTOM else PicturePlace.TOP
    }
}
