package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.studio.MachinePaths
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.document.DocKeys
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportManifest
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportRequest
import io.github.clacy44.creative.studio.export.model.ExportSelection
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.export.model.ManifestHero
import io.github.clacy44.creative.studio.export.model.ManifestItem
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.render.BrandRender
import io.github.clacy44.creative.studio.render.ComputeGate
import io.github.clacy44.creative.studio.render.RenderService
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.exportFileName
import io.github.clacy44.creative.studio.render.exportRelativePath
import io.github.clacy44.creative.studio.review.CreativeState
import io.github.clacy44.creative.studio.review.brandStampOf
import io.github.clacy44.creative.studio.review.countsFor
import io.github.clacy44.creative.studio.review.creativeState
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.UploadBatch
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.newId
import io.github.clacy44.creative.studio.workspace.nowIso
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The most creatives one export may name; a campaign is far below it (formats x products x locales). */
private const val MAX_KEYS = 2_000

/** What an export will write: the creatives (in order) and the ones already known to be missing. */
private class Plan(
    val keys: List<DocKey>,
    val skipped: List<ExportSkipped>
)

/**
 * Writes the creatives of a campaign as image files and a ZIP. Each is drawn from its saved revision at scale 1
 * (no layer is added, and nothing is drawn onto the ad besides its layers), named as in
 * [exportFileName], and recorded with the review of exactly that revision (or
 * "not reviewed"), its approval and its hero's provenance. The work is a job (kind EXPORT) on the runner: [start]
 * checks the request and answers at once; the job emits one event per creative and ends with the exportId.
 *
 * Files go into exports/<exportId>/<productId>/<ratio folder>/ (see [exportRelativePath]), then manifest.json, then the
 * ZIP (written under a temporary name and renamed, and holding manifest.json), and export.json last, so the record that
 * lists an export exists only when the export is whole. A cancelled or failed export removes its folder.
 */
class Exporter(
    private val campaigns: CampaignStore,
    private val documents: DocumentStore,
    private val reviews: ReviewStore,
    private val brands: BrandStore,
    private val exports: ExportStore,
    private val assets: AssetStore,
    private val renderContexts: StudioRenderContexts,
    private val workspace: Workspace,
    private val machinePaths: MachinePaths,
    private val jobRunner: JobRunner,
    private val computeGate: ComputeGate,
    private val docKeys: DocKeys,
    private val documentService: DocumentService,
    private val renderService: RenderService,
    private val hooks: StudioHooks = StudioHooks()
) {

    /** Checks [request] (a 400 saying what is wrong) and queues the job; the returned job is QUEUED. */
    fun start(campaignId: String, request: ExportRequest): Job {
        val campaign = campaigns.require(campaignId)
        val plan = plan(campaign, request)
        val asJson = studioJson.encodeToJsonElement(ExportRequest.serializer(), request) as JsonObject

        return jobRunner.submit(JobKind.EXPORT, campaign.id, asJson) { jobContext ->
            val result = run(jobContext, campaign.id, request, plan)

            if (!jobContext.isCancelled)
                result["exportId"]?.jsonPrimitive?.content?.let { startDelivery(jobContext, campaign.id, it) }

            result
        }
    }

    /**
     * Tells the delivery that [exportId] is whole. This runs after [run] has returned, outside the try that removes the
     * export's folder, so nothing it does can remove an export. A refusal of the delivery is not an error of the export: it
     * is a warning event of the export job, and the job's result does not change. Only a class name of an unexpected
     * failure is logged, never its message.
     */
    private fun startDelivery(jobContext: JobContext, campaignId: String, exportId: String) {
        val told = try {
            hooks.exportFinished(campaignId, exportId)
            return
        } catch (e: ApiException) {
            e.message.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.warn("The delivery could not be started after an export ({}).", e.javaClass.simpleName)
            "The delivery hit a problem on the server."
        }

        jobContext.emit("warning", "The delivery was not started: $told Choose Deliver on this export.", "export")
    }

    private fun plan(campaign: Campaign, request: ExportRequest): Plan {
        if (request.selection != ExportSelection.KEYS && request.keys != null)
            throw badRequest("\"keys\" goes with the selection \"keys\" only; the selection \"${selectionName(request.selection)}\" chooses by itself.")

        val existing = documents.keys(campaign.id)

        return when (request.selection) {
            ExportSelection.ALL -> {
                if (existing.isEmpty())
                    throw badRequest("This campaign has no creatives to export yet. Create the creatives first.")

                Plan(keys = existing, skipped = emptyList())
            }
            ExportSelection.APPROVED -> {
                // A first look, to refuse a request with nothing to export; each creative is checked again, under the
                // campaign lock, when it is written.
                val approvals = reviews.approvals(campaign.id)
                val brandStamp = brandStampOf(brands, campaign.brandId)
                val approved = existing.filter { key ->
                    val state = creativeState(
                        documents = documents,
                        campaignId = campaign.id,
                        key = key,
                        brand = brandStamp
                    )

                    approvals[key.toString()].countsFor(state)
                }

                if (approved.isEmpty())
                    throw badRequest(
                        "No creative is approved as it is now (an edit to a creative, or a saved brand kit, takes its approval away), so there is nothing to export. " +
                            "Approve creatives in the review, or export a selection or all of them."
                    )

                Plan(keys = approved, skipped = emptyList())
            }
            ExportSelection.KEYS -> {
                val asked = request.keys.orEmpty().distinct()

                if (asked.isEmpty())
                    throw badRequest("The selection \"keys\" needs at least one creative in \"keys\".")

                if (asked.size > MAX_KEYS)
                    throw badRequest("An export names at most $MAX_KEYS creatives.")

                val parsed = asked.map { text ->
                    docKeys.askedKey(campaign, text, "\"${text.take(80)}\" is not a creative key; a key is productId/formatId/locale.")
                }.distinct()
                val have = parsed.filter { it in existing }

                if (have.isEmpty())
                    throw badRequest("None of the creatives you chose exists in this campaign, so there is nothing to export.")

                val missing = parsed
                    .filter { it !in existing }
                    .map { ExportSkipped(it.toString(), "This creative does not exist; create it first.") }

                Plan(keys = have, skipped = missing)
            }
        }
    }

    private fun selectionName(selection: ExportSelection) = studioJson
        .encodeToJsonElement(ExportSelection.serializer(), selection)
        .toString()
        .trim('"')

    private suspend fun run(
        jobContext: JobContext,
        campaignId: String,
        request: ExportRequest,
        plan: Plan
    ): JsonObject {
        val campaign = withContext(Dispatchers.IO) { campaigns.require(campaignId) }
        computeGate.warmKit(campaignId)

        val jpeg = request.format == ExportFormat.JPEG
        val id = newId("exp")
        val dir = workspace.exportDir(campaignId, id)
        val skipped = plan.skipped.toMutableList()
        val items = ArrayList<ManifestItem>()
        val uploads = workspace.uploads()

        try {
            withContext(Dispatchers.IO) { Files.createDirectories(dir) }
            plan.skipped.forEach {
                jobContext.emit(
                    type = "warning",
                    message = "${it.key}: ${it.reason}",
                    stage = "export",
                    data = buildJsonObject { put("key", it.key) }
                )
            }

            val plannedSuffix = if (plan.keys.size == 1) "" else "s"
            jobContext.emit("stageStarted", "Exporting ${plan.keys.size} creative$plannedSuffix.", "export")

            for ((index, key) in plan.keys.withIndex()) {
                jobContext.ensureActive()

                // The document, its review and its approval are read together, under the campaign lock; the drawing is
                // not.
                val snapshot = workspace.withCampaignLock(campaignId) {
                    withContext(Dispatchers.IO) { snapshotOf(campaign, key) }
                }
                beforeDrawing(key)

                val outcome = exportOne(
                    campaign = campaign,
                    key = key,
                    jpeg = jpeg,
                    selection = request.selection,
                    snapshot = snapshot,
                    dir = dir,
                    uploads = uploads
                )

                when (outcome) {
                    is Outcome.Written -> {
                        items += outcome.item
                        jobContext.emit(
                            type = "creativeDone",
                            message = "Exported $key.",
                            stage = "export",
                            data = buildJsonObject {
                                put("key", key.toString())
                                put("file", outcome.item.file)
                                put("revision", outcome.item.revision)
                                put("bytes", outcome.item.bytes)
                                put("index", index + 1)
                                put("total", plan.keys.size)
                            }
                        )
                    }
                    is Outcome.NotWritten -> {
                        skipped += ExportSkipped(key.toString(), outcome.reason)
                        jobContext.emit(
                            type = "creativeFailed",
                            message = "$key was not exported: ${outcome.reason}",
                            stage = "export",
                            data = buildJsonObject {
                                put("key", key.toString())
                                put("reason", outcome.reason)
                            }
                        )
                    }
                }
            }

            if (items.isEmpty())
                throw JobFailure("None of the creatives could be exported: " + skipped.joinToString("; ") { "${it.key} (${it.reason})" })

            jobContext.ensureActive()
            jobContext.emit("stageStarted", "Packing the ZIP.", "package")

            val zipName = "$campaignId-$id.zip"
            val record = ExportRecord(
                id = id,
                campaignId = campaignId,
                createdAt = nowIso(),
                format = request.format,
                items = items.map {
                    ExportItem(
                        key = it.key,
                        file = it.file,
                        revision = it.revision,
                        worst = it.worst,
                        approved = it.approved,
                        bytes = it.bytes
                    )
                },
                zip = zipName,
                skipped = skipped
            )
            val manifest = ExportManifest(
                id = id,
                campaignId = campaignId,
                createdAt = record.createdAt,
                format = request.format,
                items = items,
                zip = zipName,
                skipped = skipped
            )
            uploads.finish()
            withContext(Dispatchers.IO) {
                workspace.writeJsonAtomic(dir.resolve("manifest.json"), manifest, ExportManifest.serializer())
                zip(
                    dir = dir,
                    zipName = zipName,
                    files = items.map { it.file },
                    jobContext = jobContext
                )
            }
            jobContext.ensureActive()

            // The record is what makes the export exist, so a cancel that arrives during its write must not undo it:
            // the job still ends cancelled, with the export kept, as before.
            withContext(NonCancellable) { withContext(Dispatchers.IO) { exports.put(record) } }

            val exportedSuffix = if (items.size == 1) "" else "s"
            jobContext.emit("stageFinished", "Exported ${items.size} creative$exportedSuffix.", "package")

            return buildJsonObject { put("exportId", id) }
        } catch (e: Throwable) {
            // Also when the job was cancelled: the half-written export is always removed. The IO hop is inside
            // NonCancellable so that a cancelled caller cannot replace [e] when the hop returns.
            withContext(NonCancellable) {
                uploads.abandon()
                withContext(Dispatchers.IO) {
                    try {
                        workspace.deleteTree(dir)
                    } catch (cleanup: Exception) {
                        e.addSuppressed(cleanup)
                    }
                }
            }

            throw e
        }
    }

    private sealed interface Outcome {
        class Written(val item: ManifestItem) : Outcome

        class NotWritten(val reason: String) : Outcome
    }

    /**
     * What one creative is, read together: its saved document, what it is now, and the review and approval stored for
     * it.
     */
    private class Snapshot(
        val document: CreativeDocument?,
        val state: CreativeState?,
        val approval: Approval?,
        val review: ReviewResult?,
        /** The brand kit as drawn with, taken once: the seal in [state] and the picture both use this one revision. */
        val brand: BrandRender?
    )

    private suspend fun snapshotOf(campaign: Campaign, key: DocKey): Snapshot {
        val stamped = documentService.readStamped(campaign.id, key)
            ?: return Snapshot(
                document = null,
                state = null,
                approval = null,
                review = null,
                brand = null
            )

        // The brand kit is taken here, once, and its revision is what the approval is judged against; the drawing below
        // uses this same object, so a brand kit saved after this point (it takes a different lock) cannot make a
        // picture that the approval does not cover.
        val brand = try {
            renderContexts.forBrand(campaign.brandId)
        } catch (_: ApiException) {
            return Snapshot(
                document = stamped.document,
                state = null,
                approval = null,
                review = null,
                brand = null
            )
        }

        val state = CreativeState(stamped.document.revision, stamped.stamp.sha256, brand.stamp)

        return Snapshot(
            document = stamped.document,
            state = state,
            approval = reviews.approvals(campaign.id)[key.toString()],
            review = reviews.readReview(campaign.id, key),
            brand = brand
        )
    }

    /**
     * Called after a creative has been read and judged and before it is drawn; tests use it to change the brand kit at
     * that moment.
     */
    internal var beforeDrawing: (DocKey) -> Unit = {}

    /**
     * Draws the snapshot's document (on the compute pool) and writes the file (on the IO pool); the reason in plain
     * words when it cannot be done.
     */
    private suspend fun exportOne(
        campaign: Campaign,
        key: DocKey,
        jpeg: Boolean,
        selection: ExportSelection,
        snapshot: Snapshot,
        dir: Path,
        uploads: UploadBatch
    ): Outcome {
        val document = snapshot.document ?: return Outcome.NotWritten("The creative was deleted before it could be exported.")
        val brand = snapshot.brand ?: return Outcome.NotWritten("Its brand kit cannot be used to draw.")
        val approved = snapshot.approval.countsFor(snapshot.state)

        if (selection == ExportSelection.APPROVED && !approved)
            return Outcome.NotWritten("It was changed after it was approved, or its brand kit was, so its approval no longer counts.")

        val (name, bytes) = try {
            withContext(Dispatchers.Default) { renderService.exportCreative(campaign, key, document, jpeg, brand) }
        } catch (e: ApiException) {
            return Outcome.NotWritten(machinePaths.hide(e.message ?: "It could not be drawn."))
        }

        val path = exportRelativePath(
            key = key,
            width = document.artboard.width,
            height = document.artboard.height,
            fileName = name
        )

        // The write suspends for room in the upload queue, and with no bucket it is the file write itself.
        uploads.write(dir.resolve(path), bytes)

        val hero = withContext(Dispatchers.IO) { heroOf(document) }
        val review = snapshot.review?.takeIf { it.countsFor(snapshot.state) }

        return Outcome.Written(
            ManifestItem(
                key = key.toString(),
                file = path,
                revision = document.revision,
                worst = review?.worst ?: Status.NOT_CHECKED,
                approved = approved,
                bytes = bytes.size.toLong(),
                review = if (review != null) "reviewed" else "not reviewed",
                reviewedAt = review?.reviewedAt,
                outcomes = review?.outcomes,
                hero = hero,
                brandRevision = brand.seal,
                brandInstance = brand.meta.instance
            )
        )
    }

    private fun heroOf(document: CreativeDocument): ManifestHero? {
        val pictures = document.layers.filterIsInstance<Layer.Image>()
        val product = pictures.firstOrNull { it.slot == "product" }
        val layer = product ?: pictures.firstOrNull { it.slot == "hero" } ?: return null
        val asset = assets.get(layer.asset) ?: return ManifestHero(layer.asset)

        return ManifestHero(
            assetId = asset.id,
            name = asset.name,
            sha256 = asset.file.sha256,
            provenance = asset.provenance
        )
    }

    /**
     * exports/<id>/<zipName> holding [files] (relative paths, kept as the tree they are) and manifest.json at its root,
     * written under a temporary name first.
     */
    private fun zip(dir: Path, zipName: String, files: List<String>, jobContext: JobContext) {
        val part = dir.resolve("$zipName.part")
        ZipOutputStream(Files.newOutputStream(part)).use { zip ->
            for (name in files + "manifest.json") {
                jobContext.ensureActive()
                zip.putNextEntry(ZipEntry(name))
                Files.copy(dir.resolve(name), zip)
                zip.closeEntry()
            }
        }

        workspace.publish(part, dir.resolve(zipName))
    }
}
