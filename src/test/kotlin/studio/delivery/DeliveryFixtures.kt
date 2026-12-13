package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.review.model.Approval
import java.nio.file.Files

/** The campaign of the fixture exports. */
const val FIXTURE_CAMPAIGN = "spring-tea"

/** The export that the fixtures write unless they are given another id. */
const val FIXTURE_EXPORT = "exp_0123456789ab"

/** One creative of a fixture export: its [name], how the export recorded it, and the [size] of its picture. */
class FixtureCreative(
    val name: String,
    val approved: Boolean = true,
    val worst: Status = Status.PASS,
    val size: Int = 64,
    val approve: Boolean = true,
    val approvalRevision: Long = 3
)

/** The key of the fixture creative called [name]. */
fun fixtureKey(name: String) = "alpha/feed-square/$name"

/** The picture bytes of [creative]: the same on every call. */
fun fixturePicture(creative: FixtureCreative) = ByteArray(creative.size) { ((it * 31 + creative.name.hashCode()) % 251).toByte() }

/**
 * Writes an export of [creatives] (its record, its pictures, and the approvals they say) into this studio's workspace and
 * returns its items.
 */
fun StudioApp.makeFixtureExport(
    vararg creatives: FixtureCreative,
    id: String = FIXTURE_EXPORT,
    skipped: List<ExportSkipped> = emptyList()
): List<ExportItem> {
    val folder = workspace.exportDir(FIXTURE_CAMPAIGN, id)
    Files.createDirectories(folder.resolve("files"))
    val items = creatives.map { creative ->
        val key = fixtureKey(creative.name)
        Files.write(folder.resolve("files/${creative.name}.jpg"), fixturePicture(creative))

        if (creative.approve)
            reviews.approve(FIXTURE_CAMPAIGN, Approval(key, creative.approvalRevision, "2026-01-01T00:00:00Z"))

        ExportItem(key, "files/${creative.name}.jpg", 3, creative.worst, creative.approved, creative.size.toLong())
    }
    exports.put(ExportRecord(id, FIXTURE_CAMPAIGN, "2026-12-11T10:00:00Z", ExportFormat.JPEG, items, "spring-tea.zip", skipped))

    return items
}

/** A receiver that gives a receipt for each creative and {"ok": true} for the summary. */
fun Stubs.receiving(): WebhookStub = of { request ->
    if ("export.finished" in request.body.take(60)) HttpReply(200, """{"ok":true}""")
    else HttpReply(200, """{"driveFileId":"drive-${request.body.length}"}""")
}

/** Saves the stub as the webhook, with the made-up key. */
suspend fun StudioApp.useWebhook(stub: WebhookStub, path: String = STUB_PATH, key: String = TEST_HOOK_KEY) {
    webhookSettings.save(stub.baseUrl + path, key)
}
