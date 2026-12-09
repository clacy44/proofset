package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.reviewCreative
import io.github.clacy44.creative.pipeline.check.worst
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.missingBrandKit
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.revisionConflict
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.picture.model.ApprovalRequest
import io.github.clacy44.creative.studio.render.ComputeGate
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ApprovalSummary
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject

/**
 * How many creatives are drawn and checked at once; each review draws the creative twice, so this bounds memory as well
 * as CPU.
 */
private val REVIEW_PARALLELISM = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)

/**
 * Review and approval (D.5, G.2). A review draws the saved revision of a creative, runs the pipeline's own
 * [reviewCreative] on it and stores the result next to the campaign's other reviews, tagged with the revision, the
 * document hash, the brand kit instance and the kit seal it was made on (CreativeSeal.kt). A result for any other
 * revision, document or brand kit is stale: it is still shown, it says so, and nothing counts it. An approval needs a
 * review of exactly the revision, document and brand kit being approved and no blocking outcome in it, so nothing is
 * ever marked compliant that was not checked.
 */
class ReviewService(
    private val computeGate: ComputeGate,
    private val campaigns: CampaignStore,
    private val locks: CampaignLocks,
    private val documents: DocumentStore,
    private val documentService: DocumentService,
    private val brands: BrandStore,
    private val reviews: ReviewStore,
    private val renderContexts: StudioRenderContexts,
    private val assets: AssetStore
) {
    /**
     * POST D/review: reviews the current saved revision of the creative and stores the result. 404 when the creative
     * does not exist.
     */
    suspend fun review(campaignId: String, key: DocKey): ReviewResult = computeGate.computing(campaignId) {
        val (campaign, read) = withContext(Dispatchers.IO) {
            // One read gives the document and the hash of its bytes, so the result is sealed to exactly what was drawn.
            campaigns.require(campaignId) to documentService.readStamped(campaignId, key)
        }
        val (document, stamp) = read
            ?: throw notFound("There is no creative $key in campaign $campaignId; build it first.")
        val result = reviewOf(campaign, key, document, stamp.sha256)
        beforeStoring(key)

        locks.withCampaignLock(campaignId) {
            withContext(Dispatchers.IO) {
                // The creative and its brand kit are read again: the drawing took time, and either may have moved while
                // it did.
                val brand = brandStampOf(brands, campaign.brandId)
                val now = creativeState(documents, campaignId, key, brand)
                    ?: throw notFound("There is no creative $key in campaign $campaignId; build it first.")
                val existing = reviews.readReview(campaignId, key)

                // This result replaces the stored one when it counts for the creative as it is now, or when the stored
                // one does not and this one is not older (a slower review of an older revision, or of an older brand
                // kit, must not replace a newer one).
                val replaces = result.countsFor(now) || existing == null ||
                    (!existing.countsFor(now) && existing.revision <= result.revision &&
                        (existing.brandInstance != result.brandInstance ||
                        (existing.brandRevision ?: -1) <= (result.brandRevision ?: -1)))
                if (replaces) reviews.writeReview(campaignId, key, result)

                // The answer is the review the caller asked for, said as it stands now, written or not.
                present(result, now, reviews.approvals(campaignId)[key.toString()])
            }
        }
    }

    /**
     * Called after a review has been drawn and before it is stored; tests use it to change the creative or its brand
     * kit at that moment.
     */
    internal var beforeStoring: (DocKey) -> Unit = {}

    /**
     * [stored] as a client sees it: stale (with the reason) when it no longer counts for [now], and carrying the
     * approval of the creative, but only an approval that counts for [now] as well. A creative that cannot be placed
     * ([now] null) has lost its brand kit.
     */
    private fun present(stored: ReviewResult, now: CreativeState?, approval: Approval?): ReviewResult {
        val reason = if (now == null) StaleReason.BRAND_KIT_CHANGED else stored.staleReason(now)
        val summary = approval
            ?.takeIf { it.countsFor(now) }
            ?.let { ApprovalSummary(it.revision, it.approvedAt, it.note.ifBlank { null }) }

        return stored.copy(stale = reason != null, staleReason = reason, approval = summary)
    }

    /**
     * GET /reviews: the stored result of every creative that has one, as [current] shows it, without running any check
     * again.
     */
    fun all(campaignId: String): List<ReviewResult> {
        val campaign = campaigns.require(campaignId)
        val approvals = reviews.approvals(campaignId)
        val brandStamp = brandStampOf(brands, campaign.brandId)

        return documents.keys(campaignId).mapNotNull { key ->
            val stored = reviews.readReview(campaignId, key) ?: return@mapNotNull null
            val state = creativeState(
                documents = documents,
                campaignId = campaignId,
                key = key,
                brand = brandStamp
            )

            present(stored, state, approvals[key.toString()])
        }
    }

    /**
     * GET D/review: the stored result, marked stale (with the reason) when the creative or its brand kit has changed
     * since it was made. 404 when it was never reviewed.
     */
    fun current(campaignId: String, key: DocKey): ReviewResult {
        val campaign = campaigns.require(campaignId)

        // Reading a stored record needs the creative to exist, not its brand kit: a creative whose kit is gone is shown
        // as stale (kit changed).
        if (documents.stamp(campaignId, key) == null) throw notFound(
            "There is no creative $key in campaign $campaignId."
        )

        val now = stateOf(campaign, key)
        val stored = reviews.readReview(campaignId, key)
            ?: throw notFound("The creative $key has not been reviewed yet.")

        return present(stored, now, reviews.approvals(campaignId)[key.toString()])
    }

    private fun stateOf(campaign: Campaign, key: DocKey): CreativeState? =
        creativeState(
            documents = documents,
            campaignId = campaign.id,
            key = key,
            brand = brandStampOf(brands, campaign.brandId)
        )

    /**
     * Reviews [keys] (a few at a time) and returns the results in the order given. A creative that cannot be reviewed
     * throws its error, unless [onFailure] is given: it is told and the others go on.
     */
    suspend fun reviewKeys(
        campaignId: String,
        keys: List<DocKey>,
        onFailure: ((DocKey, ApiException) -> Unit)? = null
    ): List<ReviewResult> {
        val limit = Semaphore(REVIEW_PARALLELISM)

        return coroutineScope {
            keys
                .map { key ->
                    async(Dispatchers.Default) {
                        limit.withPermit {
                            try {
                                review(campaignId, key)
                            } catch (e: ApiException) {
                                if (onFailure == null) throw e
                                onFailure(key, e)
                                null
                            }
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
    }

    /**
     * POST D/approval: 409 revision_conflict, then not_reviewed, then blocking_issues (details.outcomes), else the
     * approval is stored.
     */
    suspend fun approve(
        campaignId: String,
        key: DocKey,
        request: ApprovalRequest
    ): Approval = computeGate.computing(campaignId) {
        withContext(Dispatchers.IO) { campaigns.require(campaignId) }

        locks.withCampaignLock(campaignId) {
            withContext(Dispatchers.IO) {
                val campaign = campaigns.require(campaignId)
                val (document, stamp) = documentService.readStamped(campaignId, key)
                    ?: throw notFound("There is no creative $key in campaign $campaignId; build it first.")
                if (request.revision != document.revision) throw revisionConflict(document.revision)

                val brand = brandStampOf(brands, campaign.brandId) ?: throw missingBrandKit(campaign.brandId)
                val now = CreativeState(document.revision, stamp.sha256, brand)
                val stored = reviews.readReview(campaignId, key)
                val review = stored?.takeIf { it.countsFor(now) }
                    ?: throw conflict(
                        "not_reviewed",
                        if (stored?.staleReason(now) == StaleReason.BRAND_KIT_CHANGED) {
                            "This creative was reviewed before its brand kit changed. " +
                                "Review it again, then approve it."
                        } else {
                            "This creative has not been reviewed at revision ${document.revision}. " +
                                "Review it, then approve it."
                        }
                    )
                val blocking = review.outcomes.filter { it.status == Status.BLOCKING }
                if (blocking.isNotEmpty()) {
                    val things = if (blocking.size == 1) "thing" else "things"
                    throw conflict(
                        "blocking_issues",
                        "This creative has ${blocking.size} $things" +
                            " to fix and cannot be approved yet: ${blocking.first().message}",
                        buildJsonObject {
                            put(
                                "outcomes",
                                studioJson.encodeToJsonElement(ListSerializer(CheckOutcome.serializer()), blocking)
                            )
                        }
                    )
                }

                Approval(
                    key = key.toString(),
                    revision = document.revision,
                    approvedAt = nowIso(),
                    note = request.note?.trim().orEmpty(),
                    documentHash = now.documentHash,
                    brandRevision = now.brand.revision,
                    brandInstance = now.brand.instance
                ).also { reviews.approve(campaignId, it) }
            }
        }
    }

    /** DELETE D/approval: the approval, if there is one, is removed. */
    suspend fun revoke(campaignId: String, key: DocKey) {
        withContext(Dispatchers.IO) { campaigns.require(campaignId) }

        locks.withCampaignLock(campaignId) {
            withContext(Dispatchers.IO) {
                reviews.approvals(campaignId).keys
                    .filter { it.equals(key.toString(), ignoreCase = true) }
                    .forEach { reviews.removeApproval(campaignId, it) }
            }
        }
    }

    private suspend fun reviewOf(
        campaign: Campaign,
        key: DocKey,
        document: CreativeDocument,
        documentHash: String
    ): ReviewResult {
        val problems = validateDocument(document)
        if (problems.isNotEmpty()) throw invalid(
            "The saved creative $key has problems and cannot be reviewed.",
            problems
        )

        val brand = renderContexts.forBrand(campaign.brandId)
        val renderContext = brand.context(key.locale)
        val rendered = renderDocument(document = document, renderContext = renderContext, scale = 1.0)
        val copy = document.layers
            .filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }
            .map { it.id }
            .toSet()
        val background = renderDocument(
            document = document,
            renderContext = renderContext,
            scale = 1.0,
            hide = copy
        )
        val outcomes = reviewCreative(
            document = document,
            rendered = rendered,
            background = background,
            renderContext = renderContext,
            brand = brand.kit,
            facts = factsOf(campaign, document)
        )

        return ReviewResult(
            key = key.toString(),
            revision = document.revision,
            reviewedAt = nowIso(),
            worst = worst(outcomes),
            outcomes = outcomes,
            documentHash = documentHash,
            brandRevision = brand.seal,
            brandInstance = brand.meta.instance
        )
    }

    /**
     * What the run knows about [document] that the document alone does not say: what the asset library knows about its
     * pictures (which are stand-ins, which were generated, which from a reference photo), and which of its words the
     * campaign marks as written by a model and not yet confirmed.
     */
    private fun factsOf(campaign: Campaign, document: CreativeDocument): CreativeFacts {
        val assetIds = document.layers
            .filterIsInstance<Layer.Image>()
            .map { it.asset }
            .toSet()
        val provenance = assetIds.associateWith { assets.get(it)?.provenance }
        val generated = provenance.filterValues { it != null && it.origin == AssetOrigin.GENERATED && !it.placeholder }

        return CreativeFacts(
            placeholderAssets = provenance.filterValues { it?.placeholder == true }.keys,
            generatedAssets = generated.keys,
            generatedFromReference = generated.filterValues { it!!.derivedFrom.isNotEmpty() }.keys,
            machineTranslated = machineTranslatedLayers(campaign, document)
        )
    }
}
