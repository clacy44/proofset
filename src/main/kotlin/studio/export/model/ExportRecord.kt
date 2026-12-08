package io.github.clacy44.creative.studio.export.model

import io.github.clacy44.creative.pipeline.check.Status
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ExportRecord(
    val id: String, // "exp_" + 12
    val campaignId: String,
    val createdAt: String,
    val format: ExportFormat,
    val items: List<ExportItem>,
    val zip: String,
    /**
     * Creatives that were asked for (or selected) and not written, each with the reason; empty for an export that wrote
     * everything.
     */
    val skipped: List<ExportSkipped> = emptyList()
)

/** A creative that is not in the export: [key] and a plain sentence saying why. */
@Serializable
data class ExportSkipped(
    val key: String,
    val reason: String
)

@Serializable
enum class ExportFormat {
    @SerialName("png") PNG,
    @SerialName("jpeg") JPEG,
}

@Serializable
data class ExportItem(
    val key: String,
    val file: String,
    val revision: Long,
    val worst: Status,
    val approved: Boolean,
    val bytes: Long
)
