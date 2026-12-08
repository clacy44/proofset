package io.github.clacy44.creative.pipeline.document.style

import io.github.clacy44.creative.pipeline.document.Point
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How a picture is toned before it is drawn: none leaves its colors, mono turns it to grays, tinted lays a color over
 * the grays, deep turns it to grays that are darker and stronger in contrast than mono's, so that a light backdrop
 * reads as a dark photograph (ImageTone.kt in the renderer).
 */
@Serializable
enum class ToneMode {
    @SerialName("none") NONE,
    @SerialName("mono") MONO,
    @SerialName("tinted") TINTED,
    @SerialName("deep") DEEP,
}

/** The share, in 100, of the tint color that a tinted picture shows over its grays when the tone does not say. */
const val DEFAULT_TONE_AMOUNT = 70

/**
 * The tone of a picture. [tint] is the color a tinted picture is laid over with, [amount] its share in 100 (0 to 100);
 * a mono or a plain picture has no use for either.
 */
@Serializable
data class ImageTone(
    val mode: ToneMode = ToneMode.NONE,
    val tint: ColorRef? = null,
    val amount: Int = DEFAULT_TONE_AMOUNT
)

@Serializable
data class Crop(
    val focusX: Double = 0.5,
    val focusY: Double = 0.5,
    val zoom: Double = 1.0
)

@Serializable
data class Mask(
    val shape: ShapeKind,
    val cornerRadius: Double = 0.0,
    val points: List<Point> = emptyList()
)

@Serializable
enum class ImageFit {
    @SerialName("cover") COVER,
    @SerialName("contain") CONTAIN,
}
