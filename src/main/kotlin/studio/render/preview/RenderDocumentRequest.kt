package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import kotlinx.serialization.Serializable

/** The body of POST render/document: a document to draw as sent, saved or not. [scale] is one of 0.25, 0.5, 1 and 2. */
@Serializable
data class RenderDocumentRequest(
    val locale: String,
    val scale: Double,
    val document: CreativeDocument
)
