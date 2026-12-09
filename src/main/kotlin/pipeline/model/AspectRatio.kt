package io.github.clacy44.creative.pipeline.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The three social ad shapes the pipeline produces, with their output size in pixels. */
@Serializable
enum class AspectRatio(
    val label: String,
    val width: Int,
    val height: Int
) {

    @SerialName("1:1")
    SQUARE("1:1", 1080, 1080),

    @SerialName("9:16")
    PORTRAIT("9:16", 1080, 1920),

    @SerialName("16:9")
    LANDSCAPE("16:9", 1920, 1080);

    /** The label as a folder name, because ":" is not legal in a Windows path. */
    val folder: String = label.replace(":", "x")
}
