package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord

/**
 * What one run of a delivery has done so far, held by the job and filled by the loop that posts: the [ledger] as last
 * written, the keys of the creatives that were [attempted] (rule asked and a post made, or a picture that could not be
 * sent), the first reason one of them was not delivered, and, when an answer stopped the delivery, the key it stopped at and
 * the reason.
 */
internal class Posting(var ledger: DeliveryRecord) {
    val attempted = mutableSetOf<String>()

    var firstProblem: String? = null

    var stoppedAt: String? = null

    var stoppedBecause: String? = null
}
