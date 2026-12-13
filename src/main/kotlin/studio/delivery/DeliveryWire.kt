package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.studioJson
import java.util.Base64
import kotlinx.serialization.Serializable

/** The largest picture that is posted, in bytes: the most a webhook call carries once it is Base64 (decimal megabytes). */
const val MAX_PICTURE_BYTES = 3_500_000L

private const val CREATIVE_EXPORTED_EVENT = "creative.exported"

private const val EXPORT_FINISHED_EVENT = "export.finished"

/**
 * The body posted for one creative: the 15 fields the first delivery script (the Make demo kit's relay) sends, in its
 * order, as the scenario learned them. These two classes are the wire: they are built from the export's own record
 * ([creativeExported]), never from manifest.json, so hero provenance, brand-kit ids and review findings cannot reach
 * them, and they are frozen: a new meaning is a new event name, nothing is added to them. [imageBase64] is the picture as
 * standard Base64 with no line breaks. The text form names the creative and never holds the picture.
 */
@Serializable
class CreativeExported(
    val event: String = CREATIVE_EXPORTED_EVENT,
    val campaignId: String,
    val exportId: String,
    val key: String,
    val file: String,
    val approved: Boolean = true,
    val worst: Status,
    val revision: Long,
    val bytes: Long,
    val mime: String,
    val product: String,
    val size: String,
    val language: String,
    val review: String,
    val imageBase64: String
) {

    /** The body as it goes on the wire: compact, in declaration order, UTF-8. */
    fun toJson(): String = studioJson.encodeToString(this)

    override fun toString() = "CreativeExported(exportId=$exportId, key=$key)"
}

/**
 * The body posted once for an export, after every deliverable creative has its receipt: the 7 fields of the first
 * delivery script's summary, in its order. [sent] is the number of creatives that were delivered, [held] the number held
 * back, and [skipped] the export's own list of creatives that were asked for and not written. Frozen, as [CreativeExported]
 * is.
 */
@Serializable
class ExportFinished(
    val event: String = EXPORT_FINISHED_EVENT,
    val campaignId: String,
    val exportId: String,
    val format: ExportFormat,
    val sent: Int,
    val held: Int,
    val skipped: List<ExportSkipped>
) {

    /** The body as it goes on the wire: compact, in declaration order, UTF-8. */
    fun toJson(): String = studioJson.encodeToString(this)

    override fun toString() = "ExportFinished(exportId=$exportId, sent=$sent, held=$held)"
}

/**
 * The words of a review's worst status in the sheet the scenario fills: Passed, Passed with notes, Passed with
 * warnings, To look at and Blocked.
 */
private fun reviewLabelOf(worst: Status): String = when (worst) {
    Status.PASS -> "Passed"
    Status.INFO -> "Passed, with notes"
    Status.WARNING -> "Passed, with warnings"
    Status.NOT_CHECKED -> "To look at"
    Status.BLOCKING -> "Blocked"
}

/**
 * The body for [item] of [record], with [picture] as its image. The file is the item's file name after its last slash.
 * The key's three parts (product, size, language) go in their own fields, all three empty when the key does not split in
 * three. Only deliverable creatives are sent, so the body says the creative is approved.
 */
fun creativeExported(record: ExportRecord, item: ExportItem, picture: ByteArray): CreativeExported {
    val parts = item.key.split('/').takeIf { it.size == 3 } ?: listOf("", "", "")

    return CreativeExported(
        campaignId = record.campaignId,
        exportId = record.id,
        key = item.key,
        file = item.file.substringAfterLast('/'),
        worst = item.worst,
        revision = item.revision,
        bytes = item.bytes,
        mime = if (record.format == ExportFormat.PNG) "image/png" else "image/jpeg",
        product = parts[0],
        size = parts[1],
        language = parts[2],
        review = reviewLabelOf(item.worst),
        imageBase64 = Base64.getEncoder().encodeToString(picture)
    )
}

/**
 * The summary body for [record]: [sent] creatives delivered, [held] held back, and the record's own skipped list. Each
 * skipped reason passes through [clean] first (the delivery passes the redaction of every held secret), because a reason
 * was written for the person and leaves the machine here.
 */
fun exportFinished(record: ExportRecord, sent: Int, held: Int, clean: (String) -> String = { it }): ExportFinished = ExportFinished(
    campaignId = record.campaignId,
    exportId = record.id,
    format = record.format,
    sent = sent,
    held = held,
    skipped = record.skipped.map { it.copy(reason = clean(it.reason)) }
)

/**
 * The summary Send a test posts: the campaign "proofset-test" and the export "exp_000000000000", format jpeg, nothing sent
 * or held and nothing skipped. It is the sample of the demo kit's summary route, which posts one line and files nothing.
 */
fun testExportFinished(): ExportFinished = ExportFinished(
    campaignId = "proofset-test",
    exportId = "exp_000000000000",
    format = ExportFormat.JPEG,
    sent = 0,
    held = 0,
    skipped = emptyList()
)
