package io.github.clacy44.creative.studio.activity.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The places in the page that can start a job; a notice takes the person back to the one that started the job. */
@Serializable
enum class JobSurface {
    @SerialName("campaignCreatives") CAMPAIGN_CREATIVES,
    @SerialName("briefDesign") BRIEF_DESIGN,
    @SerialName("matrixDesign") MATRIX_DESIGN,
    @SerialName("editorDesign") EDITOR_DESIGN,
    @SerialName("picturesSheet") PICTURES_SHEET,
    @SerialName("editorReplace") EDITOR_REPLACE,
    @SerialName("editorAdd") EDITOR_ADD,
    @SerialName("exportPage") EXPORT_PAGE,
}

/**
 * Where a job was started from, as the page tells the studio: the [surface], the address [path] inside the job's own
 * campaign, and the fields that surface needs to open again as it was ([layerId] for a replaced picture layer, [purpose]
 * for the kind of picture, [well] for the product pictures screen). The fields a surface does not use are absent; see
 * [originProblem] for the rules.
 */
@Serializable
data class JobOrigin(
    val surface: JobSurface,
    val path: String,
    val layerId: String? = null,
    val purpose: String? = null,
    val well: String? = null
)
