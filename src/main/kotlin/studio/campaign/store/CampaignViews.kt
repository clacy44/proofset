package io.github.clacy44.creative.studio.campaign.store

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.studio.activity.instantOrNull
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignStatus
import io.github.clacy44.creative.studio.campaign.model.CampaignSummary
import io.github.clacy44.creative.studio.campaign.model.CampaignView
import io.github.clacy44.creative.studio.campaign.model.Counts
import io.github.clacy44.creative.studio.campaign.model.HeroState
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.review.BrandStamp
import io.github.clacy44.creative.studio.review.CreativeState
import io.github.clacy44.creative.studio.review.brandStampOf
import io.github.clacy44.creative.studio.review.countsFor
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import java.time.Instant

/**
 * The one rule for a creative that "failed": the template could not lay it out and it has no document to show instead.
 * A failure recorded beside an older document (a rebuild that did not fit keeps the old picture) is not a failed
 * creative: the picture is still there. The campaign's counts and the matrix both ask this, so the band over the matrix
 * and the matrix itself cannot disagree.
 */
fun isFailedCell(built: Boolean, failure: LayoutFailure?): Boolean = !built && failure != null

/**
 * Builds the read models of a campaign: its status and counts, the expected keys, and the list summary. Status is
 * computed on every read and never stored, so it cannot go out of date.
 */
class CampaignViews(
    private val brands: BrandStore,
    private val documents: DocumentStore,
    private val reviews: ReviewStore,
    private val assets: AssetStore,
    private val exports: ExportStore
) {

    /**
     * The locales of the campaign: the pipeline's own rule (English, then the market's language when it has a
     * translation, then every other language the brief has text for).
     */
    fun locales(campaign: Campaign): List<String> = localizedMessages(toBrief(campaign)).keys.toList()

    /** Products x formats x locales, in that order of nesting. */
    fun expectedKeys(campaign: Campaign): List<DocKey> {
        val locales = locales(campaign)

        return campaign.brief.products.flatMap { product ->
            campaign.formatIds.flatMap { formatId -> locales.map { locale -> DocKey(product.id, formatId, locale) } }
        }
    }

    /**
     * True when [campaign] marks the legal line required in any of its languages (the rule that refuses the making of a
     * layout, [LayoutContext.legalRequired]).
     */
    fun marksLegalRequired(campaign: Campaign): Boolean = locales(campaign).any { campaign.copy[it]?.legalRequired == true }

    fun view(campaign: Campaign): CampaignView {
        // The sentences and their fields are produced together, once: briefProblems is the messages of briefIssues.
        val issues = briefIssues(campaign)
        val (counts, status) = progress(campaign, issues)

        return CampaignView(
            campaign = campaign,
            status = status,
            locales = locales(campaign),
            briefProblems = issues.map { it.message },
            counts = counts,
            briefIssues = issues,
            heroes = heroesOf(campaign)
        )
    }

    /**
     * One entry per distinct product id of the brief (the first occurrence wins): what the chosen hero picture of that
     * product is.
     */
    private fun heroesOf(campaign: Campaign): Map<String, HeroState> =
        campaign.brief.products.map { it.id }.distinct().associateWith { heroState(campaign, it) }

    /**
     * What the hero chosen for [productId] is, by the test the run itself uses to tell a stand-in from a real picture
     * (see PipelineRunner.hasHeroSource): nothing chosen, or a chosen asset that is gone, is NONE; a placeholder
     * provider's output (or a copy of it) is STAND_IN; a generated picture is GENERATED; anything else (uploaded,
     * edited, derived, seeded, exported) is PHOTO. The asset's status is not consulted, as the run does not consult it
     * for a chosen hero. A product shown as a product and a backdrop with no real photograph chosen is what its cut-out
     * is.
     */
    fun heroState(campaign: Campaign, productId: String): HeroState {
        val media = campaign.media[productId]
        val chosen = media?.heroAssetId?.let(assets::get)
        // A product shown as a product and a backdrop has its picture in the cut-out, whether or not a photograph was
        // ever chosen for it.
        val asset = chosen?.takeIf { !it.provenance.placeholder }
            ?: assets.splitPictures(media)?.let { assets.get(it.product.asset) }
            ?: chosen
            ?: return HeroState.NONE

        return when {
            asset.provenance.placeholder -> HeroState.STAND_IN
            asset.provenance.origin == AssetOrigin.GENERATED -> HeroState.GENERATED
            else -> HeroState.PHOTO
        }
    }

    /** The counts of [campaign] as they are now (what its status and band are made from). */
    fun counts(campaign: Campaign): Counts = progress(campaign = campaign, problems = emptyList()).counts

    /**
     * The list entry of [campaign]. Its `updatedAt` is the moment of the campaign's latest activity, not only of its
     * record: the later of the record's own time, the newest review or approval of its creatives and its newest export
     * (see [latestActivity]).
     */
    fun summary(campaign: Campaign): CampaignSummary {
        val (counts, status, changedAt) = progress(campaign, briefIssues(campaign))
        val brandName = brands.readBrand(campaign.brandId)?.name ?: campaign.brandId

        return CampaignSummary(
            id = campaign.id,
            name = campaign.name,
            brandId = campaign.brandId,
            brandName = brandName,
            status = status,
            archived = campaign.archived,
            seeded = campaign.seeded,
            updatedAt = latestActivity(campaign.updatedAt, listOfNotNull(changedAt, newestExport(campaign))),
            coverKey = coverKey(campaign),
            counts = counts
        )
    }

    /**
     * When the newest export of [campaign] was made; null when there is none. An export record that cannot be read is
     * skipped: the time is only shown on a card, and the export pages still report the record's error.
     */
    private fun newestExport(campaign: Campaign): Instant? = exports.createdTimes(campaign.id).mapNotNull(::instantOrNull).maxOrNull()

    /**
     * A creative to stand for the campaign in lists: the first square social one that exists, else the first that
     * exists.
     */
    private fun coverKey(campaign: Campaign): String? {
        val existing = expectedKeys(campaign).filter { safely(fallback = false) { documents.exists(campaign.id, it) } }
        val square = existing.firstOrNull { it.formatId == "social-square" }

        return (square ?: existing.firstOrNull())?.toString()
    }

    /**
     * A draft brief may name a product or a locale that cannot be a folder name (the brief problems say so); such a key
     * has no document, and looking for one must not fail the whole view.
     */
    private fun <T> safely(fallback: T, lookup: () -> T): T = try {
        lookup()
    } catch (_: UnsafePathException) {
        fallback
    }

    /**
     * The [counts] of a campaign's creatives and the [status] they come to; [changedAt] is the newest review or approval
     * among them.
     */
    private data class Progress(
        val counts: Counts,
        val status: CampaignStatus,
        val changedAt: Instant?
    )

    private fun progress(campaign: Campaign, problems: List<InputProblem>): Progress {
        val expected = expectedKeys(campaign)
        val failures = documents.failures(campaign.id)
        val approvals = reviews.approvals(campaign.id)
        val brandStamp = brandStampOf(brands, campaign.brandId)
        val cells = expected.map { key ->
            cellOf(
                campaign = campaign,
                key = key,
                failure = failures[key.toString()],
                approval = approvals[key.toString()],
                brandStamp = brandStamp
            )
        }

        val counts = Counts(
            expected = expected.size,
            documents = cells.count { it.built },
            failed = cells.count { it.failed },
            blocking = cells.count { it.worst == Status.BLOCKING },
            warnings = cells.count { it.worst == Status.WARNING },
            approved = cells.count { it.approved },
            reviewed = cells.count { it.reviewed }
        )

        val status = when {
            campaign.archived -> CampaignStatus.ARCHIVED
            problems.isNotEmpty() -> CampaignStatus.DRAFT
            documents.keys(campaign.id).isEmpty() -> CampaignStatus.READY
            expected.isNotEmpty() && counts.approved == expected.size -> CampaignStatus.APPROVED
            else -> CampaignStatus.IN_PRODUCTION
        }

        return Progress(counts, status, cells.mapNotNull { it.changedAt }.maxOrNull())
    }

    /**
     * What the expected creative [key] adds to the counts of [campaign]; it reads the document and its review once. Its
     * change time is the newest of the times its review and its approval were recorded, whether or not they still
     * count.
     */
    private fun cellOf(
        campaign: Campaign,
        key: DocKey,
        failure: LayoutFailure?,
        approval: Approval?,
        brandStamp: BrandStamp?
    ): Cell {
        // Counts say what is stored: a creative whose brand kit is gone is still built, and its review and approval
        // count for nothing.
        val stamp = safely(fallback = null) { documents.stamp(campaign.id, key) }

        if (stamp == null)
            return Cell(built = false, failed = isFailedCell(built = false, failure = failure))

        val now = brandStamp?.let { CreativeState(stamp.revision, stamp.sha256, it) }
        val stored = safely(fallback = null) { reviews.readReview(campaign.id, key) }
        val review = stored?.takeIf { it.countsFor(now) }
        val changedAt = listOfNotNull(stored?.let { instantOrNull(it.reviewedAt) }, approval?.let { instantOrNull(it.approvedAt) }).maxOrNull()

        return Cell(
            built = true,
            changedAt = changedAt,
            failed = isFailedCell(built = true, failure = failure),
            reviewed = review != null,
            worst = review?.worst,
            approved = approval.countsFor(now)
        )
    }
}

/** What one expected creative of a campaign adds to its [Counts]; [worst] is set only when its review counts. */
private class Cell(
    val built: Boolean,
    val failed: Boolean,
    val reviewed: Boolean = false,
    val worst: Status? = null,
    val approved: Boolean = false,
    val changedAt: Instant? = null
)
