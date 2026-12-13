package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.review.model.Approval

/**
 * What an export's delivery has come to, counted from the ledger and the approvals now: [sent] creatives with a receipt,
 * [held] creatives without one that the rule holds back now, and [missing] creatives among the ones the delivery set out to
 * send that have no receipt and are not held (what is still to do, or failed). Of those, [notSent] were never tried in the
 * run, because the delivery stopped before them or they were held back; [done] is how many of the creatives it set out to
 * send have a receipt.
 */
internal class DeliveryCounts(
    val sent: Int,
    val held: Int,
    val missing: Int,
    val done: Int,
    val notSent: Int
)

/**
 * The counts of [items] against [ledger] and [approvals]; [candidates] are the creatives the delivery set out to send,
 * of which [DeliveryCounts.missing] counts the ones that still have no receipt and are not held by now. [attempted] are
 * the keys that were tried in this run; by default all of them.
 */
internal fun countsOf(
    items: List<ExportItem>,
    candidates: List<ExportItem>,
    ledger: DeliveryRecord,
    approvals: Map<String, Approval>,
    attempted: Set<String> = candidates.map { it.key }.toSet()
): DeliveryCounts {
    fun delivered(item: ExportItem) = ledger.creatives[item.key]?.state == SentState.DELIVERED

    fun owing(item: ExportItem) = !delivered(item) && heldReason(item, approvals) == null

    return DeliveryCounts(
        sent = items.count(::delivered),
        held = items.count { !delivered(it) && heldReason(it, approvals) != null },
        missing = candidates.count(::owing),
        done = candidates.count(::delivered),
        notSent = candidates.count { owing(it) && it.key !in attempted }
    )
}
