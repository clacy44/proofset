package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.MatrixCell
import io.github.clacy44.creative.studio.document.model.Matrix
import io.github.clacy44.creative.studio.review.brandStampOf
import io.github.clacy44.creative.studio.review.countsFor
import io.github.clacy44.creative.studio.review.creativeState
import io.github.clacy44.creative.studio.workspace.UnsafePathException

/**
 * The matrix of a campaign (G.2): the products and formats as rows and columns, the locales, and one cell for every
 * expected creative (products x formats x locales) whether or not it has been built. A review counts only for the
 * revision it was made on, and an approval of another revision is shown as stale.
 */
fun StudioApp.matrixOf(c: Campaign): Matrix {
    val failures = documents.failures(c.id)
    val approvals = reviews.approvals(c.id)
    val brandStamp = brandStampOf(brands, c.brandId)
    val cells = campaignViews.expectedKeys(c).map { key ->
        val text = key.toString()
        // A draft brief can name a product or locale that cannot be a folder name; such a creative has no document.
        val now = try { creativeState(documents, c.id, key, brandStamp) } catch (_: UnsafePathException) { null }
        val revision = try { documents.revision(c.id, key) } catch (_: UnsafePathException) { null }
        val review = if (revision == null) null else reviews.readReview(c.id, key)?.takeIf { it.countsFor(now) }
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
    return Matrix(c.brief.products, c.formatIds.mapNotNull { known[it] }, campaignViews.locales(c), cells)
}
