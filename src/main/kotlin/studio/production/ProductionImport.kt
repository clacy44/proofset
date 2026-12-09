package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.withLegacyDropKinds
import io.github.clacy44.creative.pipeline.report.RunReport
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.document.DocumentBuilder
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Saves the creatives a production run made, merged with what the person changed by hand. */
class ProductionImport(
    private val campaigns: CampaignStore,
    private val assets: AssetStore,
    private val documents: DocumentStore,
    private val renderContexts: StudioRenderContexts,
    private val documentService: DocumentService,
    private val documentBuilder: DocumentBuilder,
    private val locks: CampaignLocks
) {
    /**
     * After a run (E.2 stage 7 for the studio): the documents the pipeline made are stored under the campaign lock, so no
     * save of the editor can fall between reading a creative and writing it.
     *
     * - A creative that does not exist yet is stored as the run made it (normalized as every stored document is,
     *   DocumentNormalize.kt).
     * - One built from a template is merged with the stored one by mergeRebuild (B.4): what the person changed by hand
     *   stays.
     * - One built by hand, or whose template was chosen for it alone, is left exactly as it is.
     * - A product that had no real hero image gets the picture the run found or made as its chosen hero (F.4); a stand-in
     *   picture
     *   is replaced the first time a real one exists. Chosen heroes are never replaced, and a product shown as a product and a backdrop gets none.
     * - Creatives the layout could not place are recorded as failures; ones that now fit clear theirs.
     * - Last, every imported key is built again from the campaign as it is now, so a campaign edit made while the run was
     *   going is not
     *   lost to the older copy the run used. When nothing changed this writes nothing and so does not stale an approval.
     *
     * Returns the keys the run made, in order.
     */
    suspend fun importRun(
        jobContext: JobContext,
        campaignId: String,
        runDocs: Map<DocKey, CreativeDocument>,
        heroAssets: Map<String, String>,
        report: RunReport
    ): List<DocKey> {
        jobContext.emit("stageStarted", "Saving the creatives.", "import")

        var created = 0
        var updated = 0
        var kept = 0

        // The store calls in this block wait on disk and bucket, so it runs on IO; the three stretches of layout work
        // go back to Default.
        withContext(Dispatchers.IO) {
            locks.withCampaignLock(campaignId) {
                var campaign = campaigns.require(campaignId)
                val media = campaign.media.toMutableMap()

                for ((productId, assetId) in heroAssets) {
                    // A product shown as a product and a backdrop keeps no hero: the picture the run found for it is its
                    // backdrop.
                    if (assets.splitPictures(media[productId]) != null) continue

                    val chosen = media[productId]?.heroAssetId?.let(assets::get)
                    if (chosen == null || chosen.provenance.placeholder) {
                        media[productId] = (media[productId] ?: ProductMedia()).copy(heroAssetId = assetId)
                    }
                }

                if (media != campaign.media) {
                    campaign = campaign.copy(media = media, revision = campaign.revision + 1, updatedAt = nowIso())
                    campaigns.write(campaign)
                }

                val brand = renderContexts.forBrand(campaign.brandId)
                val failures = documents.failures(campaign.id)

                // Each creative is judged on its own; what is to be saved is collected and saved together, so that the
                // bucket gets the documents a few at a time.
                val pending = ArrayList<DocumentStore.Pending>()
                for ((key, runDoc) in runDocs.entries.sortedBy { it.key.toString() }) {
                    val current = documentService.readDocument(campaign.id, key)
                    val drawing = brand.context(key.locale)

                    when {
                        current == null -> {
                            val document = withContext(Dispatchers.Default) { normalize(runDoc, drawing) }
                            pending += DocumentStore.Pending(key, document)
                            created++
                        }

                        current.origin == null || current.origin.templateOverridden == true -> kept++

                        else -> {
                            val next = withContext(Dispatchers.Default) {
                                val merged = mergeRebuild(runDoc, current)
                                    .let { it.copy(origin = it.origin?.copy(templateOverridden = false)) }

                                // The run laid its columns out for the campaign's words; the words a person wrote into the
                                // creative are laid out for, as a rebuild does.
                                normalize(documentBuilder.restackedDocument(campaign, key, merged), drawing)
                            }

                            // The same rule as DocumentService.store: a document saved before drop kinds existed is the
                            // same creative with them filled in.
                            val same = next.copy(revision = current.revision)
                            val unchanged = same == current || same == current.withLegacyDropKinds()
                            if (unchanged) {
                                kept++
                            } else {
                                pending += DocumentStore.Pending(key, next, current.revision)
                                updated++
                            }
                        }
                    }
                }

                documents.writeMany(campaign.id, pending)
                runDocs.keys
                    .filter { it.toString() in failures }
                    .forEach { documents.setFailure(campaignId = campaign.id, key = it, failure = null) }
                report.layoutFailures.forEach {
                    documents.setFailure(campaign.id, DocKey(it.productId, it.formatId, it.locale), it)
                }

                documentService.rebuildKeys(campaign, runDocs.keys.toList())
            }
        }

        val plural = if (runDocs.size == 1) "" else "s"
        jobContext.emit(
            type = "stageFinished",
            message = "Saved ${runDocs.size} creative$plural: $created new, $updated updated, $kept left as they were.",
            stage = "import",
            data = buildJsonObject {
                put("created", created)
                put("updated", updated)
                put("kept", kept)
            }
        )

        return runDocs.keys.sortedBy { it.toString() }
    }
}
