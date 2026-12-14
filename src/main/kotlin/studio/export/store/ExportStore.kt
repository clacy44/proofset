package io.github.clacy44.creative.studio.export.store

import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.childFolders
import java.nio.file.Files
import kotlinx.serialization.SerializationException

/** campaigns/<id>/exports/<exportId>/export.json (ExportRecord) beside the exported files and the ZIP. */
class ExportStore(private val ws: Workspace) {
    fun get(campaignId: String, exportId: String): ExportRecord? =
        ws.readJson<ExportRecord>(ws.exportDir(campaignId, exportId).resolve("export.json"))

    fun put(record: ExportRecord) = ws.writeJsonAtomic(
        ws.exportDir(record.campaignId, record.id).resolve("export.json"),
        record
    )

    /**
     * Removes export folders that have no export.json: an export cut short by a restart leaves its files but no record,
     * and nothing lists them. Returns the folders removed ("campaignId/exportId").
     */
    fun removeIncomplete(): List<String> {
        val removed = ArrayList<String>()
        childFolders(ws.resolve("campaigns")).forEach { campaign ->
            childFolders(campaign.resolve("exports"))
                .filter { !Files.isRegularFile(it.resolve("export.json")) }
                .forEach { dir ->
                    ws.deleteTree(dir)
                    removed += campaign.fileName.toString() + "/" + dir.fileName.toString()
                }
        }

        return removed
    }

    /**
     * When each export of the campaign was made, as its record writes it. A record that cannot be decoded is left out, so
     * one damaged file does not hide the others.
     */
    fun createdTimes(campaignId: String): List<String> =
        childFolders(ws.resolve("campaigns", campaignId, "exports")).mapNotNull {
            try {
                ws.readJson<ExportRecord>(it.resolve("export.json"))?.createdAt
            } catch (_: SerializationException) {
                null
            }
        }

    /** The campaign's exports, newest first. */
    fun list(campaignId: String): List<ExportRecord> =
        childFolders(ws.resolve("campaigns", campaignId, "exports"))
            .mapNotNull { ws.readJson<ExportRecord>(it.resolve("export.json")) }
            .sortedByDescending { it.createdAt }
}
