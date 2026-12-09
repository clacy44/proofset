package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DOCUMENT_SCHEMA
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.legacyDropKind
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.trackOverrides
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.document.withLegacyDropKinds
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.layoutFailure
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.revisionConflict
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.MatrixCell
import io.github.clacy44.creative.studio.campaign.model.NotShownSlot
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.library.withLayoutChoice
import io.github.clacy44.creative.studio.document.model.BuildDocumentsResponse
import io.github.clacy44.creative.studio.document.model.BuildMode
import io.github.clacy44.creative.studio.document.model.DocumentView
import io.github.clacy44.creative.studio.document.model.Matrix
import io.github.clacy44.creative.studio.document.model.RebuildDocumentRequest
import io.github.clacy44.creative.studio.document.model.RestoreOutcome
import io.github.clacy44.creative.studio.document.model.SaveDocumentRequest
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.document.store.StampedDocument
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.render.ComputeGate
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.review.brandStampOf
import io.github.clacy44.creative.studio.review.countsFor
import io.github.clacy44.creative.studio.review.creativeState
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/**
 * The creative documents of a campaign: matrix, build, read, save, rebuild, delete (B.4, G.2). Every change to a
 * campaign's documents runs under that campaign's lock, so two requests cannot save over each other; reading and
 * drawing take no lock. Anything that changes a campaign hands the same operations to Propagation, which calls
 * [rebuildKeys].
 */
class DocumentService(
    private val documents: DocumentStore,
    private val campaigns: CampaignStore,
    private val reviews: ReviewStore,
    private val brands: BrandStore,
    private val formats: FormatStore,
    private val campaignViews: CampaignViews,
    private val renderContexts: StudioRenderContexts,
    private val docKeys: DocKeys,
    private val layoutChoice: LayoutChoice,
    private val documentBuilder: DocumentBuilder,
    private val computeGate: ComputeGate,
    private val locks: CampaignLocks
) {
    /**
     * The stored document, or null; a file that cannot be read is a 422 (it was damaged outside the studio), not a
     * crash.
     */
    fun readDocument(campaignId: String, key: DocKey): CreativeDocument? =
        readable(key) { documents.read(campaignId, key) }

    /** The stored document with its stamp (revision and hash of its bytes), from one read; null when there is none. */
    fun readStamped(campaignId: String, key: DocKey): StampedDocument? =
        readable(key) { documents.readStamped(campaignId, key) }

    private fun <T> readable(key: DocKey, read: () -> T): T = try {
        read()
    } catch (e: SerializationException) {
        val problem = e.message?.lineSequence()?.first() ?: "unreadable JSON"
        throw invalid("The saved creative $key cannot be read.", listOf(problem))
    } catch (e: UnsafePathException) {
        throw e // a name that cannot be a file name is a bad request (400), not a damaged file
    } catch (e: IllegalArgumentException) {
        val problem = e.message?.lineSequence()?.first() ?: "unreadable JSON"
        throw invalid("The saved creative $key cannot be read.", listOf(problem))
    }

    fun requireDocument(campaignId: String, key: DocKey): CreativeDocument =
        readDocument(campaignId, key)
            ?: throw notFound("There is no creative $key in campaign $campaignId; build it first.")

    /** The document, with the renderer's metrics for every layer. */
    suspend fun view(campaignId: String, key: DocKey): DocumentView = computeGate.computing(campaignId) {
        val (campaign, document) = withContext(Dispatchers.IO) {
            campaigns.require(campaignId) to requireDocument(campaignId, key)
        }

        viewOf(campaign, key, document)
    }

    private suspend fun viewOf(
        campaign: Campaign,
        key: DocKey,
        document: CreativeDocument,
        restored: List<RestoreOutcome>? = null
    ): DocumentView {
        val problems = validateDocument(document)
        if (problems.isNotEmpty()) throw invalid("The saved creative $key has problems.", problems)

        val brand = renderContexts.forBrand(campaign.brandId)
        val renderContext = brand.context(key.locale)

        return DocumentView(
            key = key.toString(),
            document = document,
            metrics = document.layers.associate { it.id to measureLayer(it, renderContext) },
            brandRevision = brand.seal,
            brandInstance = brand.meta.instance,
            notShown = notShownOf(document),
            restored = restored
        )
    }

    /**
     * Every slot missing from [document] and why: first the ones the person deleted (by slot), then the ones the layout
     * left out (in the order it recorded them, once per slot, and only while the slot still has no layer). A deleted
     * slot is said as deleted even when the layout also left it out.
     */
    private fun notShownOf(document: CreativeDocument): List<NotShownSlot> {
        val deleted = document.removedSlots.sorted().map { NotShownSlot(it, DropKind.DELETED) }
        val shown = document.layers.mapNotNull { it.slot }.toSet()
        val left = document.origin?.dropped.orEmpty()
            .filter { it.slot !in document.removedSlots && it.slot !in shown }
            .distinctBy { it.slot }
            .map { NotShownSlot(it.slot, it.kind ?: legacyDropKind(it.reason), it.reason) }

        return deleted + left
    }

    // ---- matrix

    suspend fun matrix(campaignId: String): Matrix {
        val campaign = withContext(Dispatchers.IO) { campaigns.require(campaignId) }

        return withContext(Dispatchers.Default) { matrixOf(campaign) }
    }

    /**
     * The matrix of a campaign (G.2): the products and formats as rows and columns, the locales, and one cell for every
     * expected creative (products x formats x locales) whether or not it has been built. A review counts only for the
     * revision it was made on, and an approval of another revision is shown as stale.
     */
    fun matrixOf(campaign: Campaign): Matrix {
        val failures = documents.failures(campaign.id)
        val approvals = reviews.approvals(campaign.id)
        val brandStamp = brandStampOf(brands, campaign.brandId)
        val cells = campaignViews.expectedKeys(campaign).map { key ->
            val text = key.toString()

            // A draft brief can name a product or locale that cannot be a folder name; such a creative has no document.
            val now = try {
                creativeState(
                    documents = documents,
                    campaignId = campaign.id,
                    key = key,
                    brand = brandStamp
                )
            } catch (_: UnsafePathException) {
                null
            }
            val revision = try {
                documents.revision(campaign.id, key)
            } catch (_: UnsafePathException) {
                null
            }

            val review = if (revision == null) {
                null
            } else {
                reviews.readReview(campaign.id, key)?.takeIf { it.countsFor(now) }
            }
            val approval = approvals[text]

            MatrixCell(
                key = text,
                productId = key.productId,
                formatId = key.formatId,
                locale = key.locale,
                exists = revision != null,
                revision = revision,
                worst = review?.worst,
                approved = revision != null && approval.countsFor(now),
                approvalStale = revision != null && approval != null && !approval.countsFor(now),
                failure = failures[text]
            )
        }
        val known = formats.all().associateBy { it.id }

        return Matrix(
            products = campaign.brief.products,
            formats = campaign.formatIds.mapNotNull { known[it] },
            locales = campaignViews.locales(campaign),
            cells = cells
        )
    }

    // ---- build

    /**
     * POST .../documents/build. Mode "missing" builds the keys that have no document; "rebuild" also rebuilds the ones
     * that have (merged with the user's edits, B.4). Keys the template cannot lay out are recorded as failures and
     * returned; a key that fails keeps its old document.
     */
    suspend fun build(campaignId: String, requested: List<String>?, mode: BuildMode): BuildDocumentsResponse {
        val campaign = withContext(Dispatchers.IO) { campaigns.require(campaignId) }
        val issues = briefIssues(campaign)
        if (issues.isNotEmpty()) throw invalid(
            "The creative brief is not complete, so nothing can be built yet.",
            issues
        )

        val expected = campaignViews.expectedKeys(campaign)
        val keys = requested?.map { text ->
            val asked = DocKey.parse(text)
                ?: throw badRequest("\"${text.take(80)}\" is not a creative key (product/format/locale).")
            val key = docKeys.canonicalKey(campaign, asked)

            expected.firstOrNull { it == key } ?: throw badRequest("The creative $key is not part of this campaign.")
        } ?: expected

        return computeGate.computing(campaignId) {
            locks.withCampaignLock(campaignId) { buildKeys(campaign, keys, mode == BuildMode.REBUILD) }
        }
    }

    /**
     * Builds [keys] under the caller's lock: new ones always; existing ones only when [rebuild] is set. The layout
     * runs on the compute pool and the reads and writes on the IO pool.
     */
    suspend fun buildKeys(campaign: Campaign, keys: List<DocKey>, rebuild: Boolean): BuildDocumentsResponse {
        val built = mutableListOf<String>()
        val failed = mutableListOf<LayoutFailure>()
        val known = withContext(Dispatchers.IO) { documents.failures(campaign.id).keys }

        // Once started, every key is rebuilt even if the caller is cancelled: a stop between two keys would leave some
        // creatives on the new design and others on the old one, and nothing repairs that later.
        withContext(NonCancellable) {
            for (key in keys) {
                val current = withContext(Dispatchers.IO) { readDocument(campaign.id, key) }
                val result: BuildResult = when {
                    current == null -> withContext(Dispatchers.Default) { documentBuilder.newDocument(campaign, key) }
                    !rebuild || current.origin == null -> continue
                    else -> withContext(Dispatchers.Default) { documentBuilder.rebuiltDocument(campaign, key, current) }
                }

                when (result) {
                    is BuildResult.Failed -> {
                        failed += result.failure
                        withContext(Dispatchers.IO) {
                            documents.setFailure(campaignId = campaign.id, key = key, failure = result.failure)
                        }
                    }
                    is BuildResult.Built -> {
                        withContext(Dispatchers.IO) {
                            store(
                                campaignId = campaign.id,
                                key = key,
                                current = current,
                                next = result.document
                            )
                            if (key.toString() in known) {
                                documents.setFailure(campaignId = campaign.id, key = key, failure = null)
                            }
                        }
                        built += key.toString()
                    }
                }
            }
        }

        return BuildDocumentsResponse(built, failed)
    }

    /**
     * Rebuilds the keys that already have a document (a campaign change reached them); used by Propagation and by the
     * import of a finished run.
     */
    suspend fun rebuildKeys(campaign: Campaign, keys: List<DocKey>): BuildDocumentsResponse =
        buildKeys(campaign, keys, rebuild = true)

    /**
     * Saves [next] unless it equals what is stored (a rebuild that changed nothing must not stale an approval). A
     * document saved before the kind of a dropped slot existed is compared with its kinds filled in, because the
     * rebuild always writes them.
     */
    private fun store(
        campaignId: String,
        key: DocKey,
        current: CreativeDocument?,
        next: CreativeDocument
    ): CreativeDocument {
        if (current != null) {
            val same = next.copy(revision = current.revision)
            if (same == current || same == current.withLegacyDropKinds()) return current
        }

        return documents.write(
            campaignId = campaignId,
            key = key,
            document = next,
            baseRevision = current?.revision
        )
    }

    // ---- save, rebuild, delete

    /**
     * PUT: the client's document, with overrides recorded and the box rules applied; 409 when it was not based on the
     * current revision.
     */
    suspend fun save(
        campaignId: String,
        key: DocKey,
        request: SaveDocumentRequest
    ): DocumentView = computeGate.computing(campaignId) {
        locks.withCampaignLock(campaignId) {
            val (campaign, current) = withContext(Dispatchers.IO) {
                campaigns.require(campaignId) to requireDocument(campaignId, key)
            }
            if (request.baseRevision != current.revision) throw revisionConflict(current.revision)

            val problems = validateDocument(request.document) + slotProblems(request.document)
            if (problems.isNotEmpty()) throw invalid(
                "This creative has problems that must be fixed before it can be saved.",
                problems
            )

            val brand = renderContexts.forBrand(campaign.brandId)
            val sent = request.document.sentOver(current)
            val tracked = clearOverrides(trackOverrides(current, sent), request.reset).withUndeletedSlots()
            val returned = if (request.reset.isNotEmpty() && tracked.origin != null) {
                returnToTemplate(campaign, key, tracked)
            } else {
                tracked
            }
            val restacked = restackedIfReworded(campaign, key, returned, current)
            val next = normalize(restacked, brand.context(key.locale))

            val saved = withContext(Dispatchers.IO) {
                documents.write(
                    campaignId = campaignId,
                    key = key,
                    document = next,
                    baseRevision = request.baseRevision
                )
            }

            viewOf(campaign, key, saved)
        }
    }

    /**
     * POST D/rebuild: the creative laid out again from the template, keeping what was changed by hand. 422 with the
     * failure when it does not fit.
     */
    suspend fun rebuild(
        campaignId: String,
        key: DocKey,
        request: RebuildDocumentRequest
    ): DocumentView = computeGate.computing(campaignId) {
        locks.withCampaignLock(campaignId) {
            val (campaign, current) = withContext(Dispatchers.IO) {
                campaigns.require(campaignId) to requireDocument(campaignId, key)
            }
            if (current.origin == null) throw badRequest(
                "This creative was not built from a template, so it cannot be laid out again."
            )

            // A made layout is looked up and the creative written under the layouts lock too, so it cannot be rejected
            // between the two.
            val saved = locks.withLayoutChoice(request.templateId) {
                // A made layout that is no choice of this campaign (another brand's, not accepted, or not for a legal
                // line marked required) is refused before anything is built.
                request.templateId?.let {
                    withContext(Dispatchers.IO) { layoutChoice.templateChosenFor(campaign, it) }
                }

                val result = withContext(Dispatchers.Default) {
                    documentBuilder.rebuiltDocument(
                        campaign = campaign,
                        key = key,
                        current = current,
                        templateId = request.templateId,
                        restore = request.restoreSlots.toSet(),
                        keep = request.keep
                    )
                }

                when (result) {
                    is BuildResult.Failed -> throw layoutFailure(result.failure)
                    is BuildResult.Built -> withContext(Dispatchers.IO) {
                        if (key.toString() in documents.failures(campaignId)) {
                            documents.setFailure(campaignId = campaignId, key = key, failure = null)
                        }
                        store(
                            campaignId = campaignId,
                            key = key,
                            current = current,
                            next = result.document
                        )
                    }
                }
            }

            // A Restore says, per slot, whether the layer is there now; for one that is not, the reason it is not
            // shown.
            val restored = request.restoreSlots.takeIf { it.isNotEmpty() }?.map { slot ->
                val shown = saved.layers.any { it.slot == slot }
                val kind = if (shown) null else notShownOf(saved).firstOrNull { it.slot == slot }?.kind

                RestoreOutcome(slot, shown, kind)
            }

            viewOf(campaign, key, saved, restored)
        }
    }

    /**
     * DELETE: the document goes, and with it its review and approval, so a later build cannot inherit an approval of
     * other content.
     */
    suspend fun delete(campaignId: String, key: DocKey) {
        withContext(Dispatchers.IO) { campaigns.require(campaignId) }

        locks.withCampaignLock(campaignId) {
            withContext(Dispatchers.IO) {
                documents.delete(campaignId, key)
                reviews.deleteReview(campaignId, key)

                // Whatever spelling an approval was stored under, it goes with the creative.
                reviews.approvals(campaignId).keys
                    .filter { it.equals(key.toString(), ignoreCase = true) }
                    .forEach { reviews.removeApproval(campaignId, it) }
            }
        }
    }

    // ---- helpers

    /**
     * Words that changed in this save are the words the columns must be laid out for; boxes the person changed in it
     * stay theirs.
     */
    private suspend fun restackedIfReworded(
        campaign: Campaign,
        key: DocKey,
        next: CreativeDocument,
        current: CreativeDocument
    ): CreativeDocument {
        if (next.origin == null || wordsOf(next) == wordsOf(current)) return next

        return documentBuilder.restackedDocument(campaign, key, next)
    }

    /**
     * Hands the named properties back to the template: the overrides go, then a merge with the template's output fills
     * them in.
     */
    private suspend fun returnToTemplate(
        campaign: Campaign,
        key: DocKey,
        document: CreativeDocument
    ): CreativeDocument {
        val templateId = document.origin?.takeIf { it.templateOverridden }?.templateId ?: campaign.templateId
        val fresh = documentBuilder.freshDocument(
            campaign = campaign,
            key = key,
            templateId = templateId,
            words = document
        )

        return when (fresh) {
            is BuildResult.Failed -> throw layoutFailure(fresh.failure)
            is BuildResult.Built -> {
                val merged = mergeRebuild(fresh = fresh.document, current = document, keepAll = true)
                val overridden = document.origin?.templateOverridden == true

                merged.copy(origin = merged.origin?.copy(templateOverridden = overridden))
            }
        }
    }
}

/**
 * The client never sets the revision, and how a creative was built is the server's to say (rebuilds change it).
 */
private fun CreativeDocument.sentOver(current: CreativeDocument): CreativeDocument = copy(
    schema = DOCUMENT_SCHEMA,
    revision = current.revision,
    origin = current.origin
)

/**
 * A slot that has a layer in the saved document is not deleted any more (the person undid the deletion): it leaves
 * removedSlots.
 */
private fun CreativeDocument.withUndeletedSlots(): CreativeDocument {
    val present = layers.mapNotNull { it.slot }.toSet()
    if (removedSlots.none { it in present }) return this

    return copy(removedSlots = removedSlots - present)
}
