package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Whether an added font can be drawn now. */
@Serializable
enum class FontState {

    /** Its file is there and is the file that was added. */
    @SerialName("ready") READY,

    /** Its file is gone, cannot be read, or is no longer the file that was added; it is not drawn. */
    @SerialName("missing") MISSING,
}
