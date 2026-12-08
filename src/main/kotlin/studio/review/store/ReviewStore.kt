package io.github.clacy44.creative.studio.review.store

import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.workspace.Workspace
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private val approvalsSerializer = MapSerializer(String.serializer(), Approval.serializer())

/** campaigns/<id>/reviews/<product>/<format>/<locale>.json (ReviewResult) and approvals.json (key -> Approval). */
class ReviewStore(private val ws: Workspace) {
    fun readReview(campaignId: String, key: DocKey): ReviewResult? =
        ws.readJson<ReviewResult>(ws.reviewFile(campaignId, key.productId, key.formatId, key.locale))

    fun writeReview(campaignId: String, key: DocKey, review: ReviewResult) =
        ws.writeJsonAtomic(ws.reviewFile(campaignId, key.productId, key.formatId, key.locale), review)

    fun deleteReview(campaignId: String, key: DocKey) {
        ws.delete(ws.reviewFile(campaignId, key.productId, key.formatId, key.locale))
    }

    fun approvals(campaignId: String): Map<String, Approval> =
        ws.readJson(ws.resolve("campaigns", campaignId, "approvals.json"), approvalsSerializer) ?: emptyMap()

    private fun writeApprovals(campaignId: String, approvals: Map<String, Approval>) =
        ws.writeJsonAtomic(ws.resolve("campaigns", campaignId, "approvals.json"), approvals, approvalsSerializer)

    fun approve(campaignId: String, approval: Approval) =
        writeApprovals(campaignId, approvals(campaignId) + (approval.key to approval))

    fun removeApproval(campaignId: String, key: String) =
        writeApprovals(campaignId, approvals(campaignId) - key)
}
