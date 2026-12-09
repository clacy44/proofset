package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import kotlinx.serialization.Serializable

sealed interface BuildResult {
    data class Built(val document: CreativeDocument) : BuildResult

    data class Failed(val failure: LayoutFailure) : BuildResult
}

@Serializable
data class LayoutFailure(
    val templateId: String,
    val formatId: String,
    val productId: String,
    val locale: String,
    val slot: String, // the element that could not be placed
    // a sentence, e.g. "the headline needs 3 lines at the 14 px minimum; this column allows 2"
    val reason: String,
    val neededPx: Double? = null,
    val availablePx: Double? = null
)

internal class LayoutAbort(val failure: LayoutFailure) : Exception(failure.reason)
