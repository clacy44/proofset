package io.github.clacy44.creative.studio.document.model

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.studio.campaign.model.MatrixCell
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /api/campaigns/{cid}/matrix: the rows, the columns and one cell for every expected creative, built or not. */
@Serializable
data class Matrix(
    val products: List<Product>,
    val formats: List<Format>,
    val locales: List<String>,
    val cells: List<MatrixCell>
)

/** POST .../documents/build. [keys] default to every expected creative; [mode] is "missing" or "rebuild". */
@Serializable
data class BuildDocumentsRequest(
    val keys: List<String>? = null,
    val mode: BuildMode
)

// Read from the page request (`mode`); no Kotlin code names `MISSING`.
@Suppress("unused")
@Serializable
enum class BuildMode {
    @SerialName("missing") MISSING,
    @SerialName("rebuild") REBUILD,
}

@Serializable
data class BuildDocumentsResponse(
    val built: List<String>,
    val failed: List<LayoutFailure>
)

/**
 * Properties of one layer to hand back to the template: they leave its overrides and take the campaign's value again.
 */
@Serializable
data class ResetOverride(
    val layerId: String,
    val properties: List<String>
)

@Serializable
data class SaveDocumentRequest(
    val baseRevision: Long,
    val document: CreativeDocument,
    val reset: List<ResetOverride> = emptyList()
)

/**
 * Which of the user's hand edits a rebuild keeps. ALL: every override survives. CONTENT: only the words and pictures
 * (text, lines, asset) of slot layers survive; position, size and style follow the template. Absent: CONTENT when the
 * template that makes the document now is not the one it was built with (a switch: a templateId asked for, or a
 * campaign whose template changed), else ALL. A switch lays the slot layers in the new template's order whatever this
 * says; ALL then keeps the properties but not the stacking.
 */
@Serializable
enum class KeepOverrides {
    @SerialName("all") ALL,
    @SerialName("content") CONTENT,
}

@Serializable
data class RebuildDocumentRequest(
    val restoreSlots: List<String> = emptyList(),
    val templateId: String? = null,
    val keep: KeepOverrides? = null
)

/** D.4: one layer as the client has it, saved or not, to be drawn alone. [scale] is one of 0.25, 0.5, 1 and 2. */
@Serializable
data class RenderLayerRequest(
    val locale: String,
    val artboard: Artboard,
    val layer: Layer,
    val scale: Double
)
