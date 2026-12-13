package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which end of the line the photograph takes in a landscape or wide banner: the start (left) or the end (right). */
@Serializable
enum class LineEnd {
    @SerialName("start") START,
    @SerialName("end") END
}

/** Where the photograph goes in a square: at the start, at the end or on top. */
@Serializable
enum class SquareSide {
    @SerialName("start") START,
    @SerialName("end") END,
    @SerialName("top") TOP
}

/**
 * Where the photograph goes in a strip: at the start, at the end or in the middle. The laws lay the window of a strip at an end of
 * the frame, so that the words and the button are neighbors: a middle is laid at the end the landscape's side word names.
 */
@Serializable
enum class StripSide {
    @SerialName("start") START,
    @SerialName("end") END,
    @SerialName("middle") MIDDLE
}

/** Where the photograph goes in an upright size (skyscraper, tall, portrait, story): on top or at the bottom. */
@Serializable
enum class UprightSide {
    @SerialName("top") TOP,
    @SerialName("bottom") BOTTOM
}

/** How much of the artboard the photograph takes along its long side: compact, regular or generous. */
@Serializable
enum class PhotoShare {
    @SerialName("compact") COMPACT,
    @SerialName("regular") REGULAR,
    @SerialName("generous") GENEROUS
}

/**
 * Where the photograph goes in each class of size, how much it takes, how it is toned and, in an inset, the mask of its
 * window. [end] is for landscape and wide; [square] for a square; [strip] for a strip, where null reads as the same side
 * as [end]; [upright] for the upright sizes. [mask] is for the inset arrangement only.
 */
@Serializable
data class PhotoDirection(
    val end: LineEnd = LineEnd.END,
    val square: SquareSide = SquareSide.END,
    val strip: StripSide? = null,
    val upright: UprightSide = UprightSide.TOP,
    val share: PhotoShare = PhotoShare.REGULAR,
    val tone: PictureTone = PictureTone.NONE,
    val mask: PictureMask = PictureMask.NONE
)
