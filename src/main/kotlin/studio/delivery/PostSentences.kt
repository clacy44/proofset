package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.studio.delivery.model.WebhookTestOutcome
import io.github.clacy44.creative.studio.delivery.model.WebhookTestView

private val triesWords = listOf("no tries", "one try", "two tries", "three tries")

private val timesWords = listOf("never", "once", "twice", "three times")

/** "three tries" for 3; the number itself when it is beyond the words. */
private fun triesText(tries: Int): String = triesWords.getOrNull(tries) ?: "$tries tries"

/** "three times" for 3; the number itself when it is beyond the words. */
private fun timesText(tries: Int): String = timesWords.getOrNull(tries) ?: "$tries times"

/**
 * What kept a post from being sent: the secure connection (an SSL exception), a connection that did not come up in time, or
 * the request itself. Only the class name is told.
 */
private fun notSentText(posted: Posted): String {
    val name = posted.exception.orEmpty()

    return when {
        name.startsWith("SSL") -> "the secure connection to the webhook could not be made ($name)"
        "Timeout" in name || name.startsWith("InterruptedIO") -> "the connection to the webhook was not made in time ($name)"
        name.startsWith("Illegal") -> "the request to the webhook could not be made ($name)"
        else -> "the connection to the webhook could not be made ($name)"
    }
}

/**
 * The studio's own sentence for [posted] in the progress of a delivery, built from the status, the outcome and at most an
 * exception's class name, never from the reply. Null for a receipt, which needs none.
 */
fun deliverySentence(posted: Posted): String? = when (posted.kind) {
    PostKind.RECEIPT -> null
    PostKind.ACCEPTED_ONLY ->
        "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. " +
            "Delivery stopped. " +
            "Make keeps what it is sent while a scenario is off: clear the webhook's queue before you switch it on, then choose Retry."
    PostKind.KEY_REFUSED -> "The webhook refused the key (HTTP ${posted.status}). Replace the key in Settings, then choose Retry."
    PostKind.SERVER_ERROR -> "Not delivered: the webhook answered HTTP ${posted.status} ${timesText(posted.tries)}."
    PostKind.UNREACHABLE ->
        "Not delivered: the webhook could not be reached (${posted.exception}), ${triesText(posted.tries)}."
    PostKind.TIMED_OUT ->
        "Not confirmed: no answer within ${posted.limitSeconds} seconds. The webhook may have filed it. Delivery stopped; look at the scenario's history before you choose Retry."
    PostKind.NO_ANSWER ->
        "Not confirmed: the connection closed after it was sent (${posted.exception}). The webhook may have filed it. Delivery stopped; look at the scenario's history before you choose Retry."
    PostKind.OVERSIZED_REPLY ->
        "Not confirmed: the webhook's answer was too large to read. The webhook may have filed it. Delivery stopped; look at the scenario's history before you choose Retry."
    PostKind.NO_RECEIPT ->
        "Not confirmed: the webhook answered HTTP ${posted.status} without a receipt, so its scenario may have filed it. Delivery stopped; check the scenario's Webhook response."
    PostKind.GATEWAY_ERROR ->
        "Not confirmed: a gateway answered HTTP ${posted.status}, so the webhook may have received it. Delivery stopped; look at the scenario's history before you choose Retry."
    PostKind.NOT_SENT -> "Not delivered: ${notSentText(posted)}; nothing was sent."
    PostKind.OTHER_STATUS -> "Not delivered: the webhook answered HTTP ${posted.status}."
}

/**
 * The sentence of Send a test for [posted], written for the Settings screen, where there is no Retry: it says what to do
 * and then to send the test again. Built from the status, the outcome and at most an exception's class name.
 */
fun testSentence(posted: Posted): String = when (posted.kind) {
    PostKind.RECEIPT -> "The webhook answered with a receipt: the address and the key work."
    PostKind.ACCEPTED_ONLY ->
        "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. Switch the scenario on, then send the test again."
    PostKind.KEY_REFUSED -> "The webhook refused the key (HTTP ${posted.status}). Replace the key, then send the test again."
    PostKind.SERVER_ERROR, PostKind.OTHER_STATUS -> "The test was not delivered: the webhook answered HTTP ${posted.status}."
    PostKind.UNREACHABLE -> "The test was not delivered: the webhook could not be reached (${posted.exception})."
    PostKind.TIMED_OUT ->
        "No answer within ${posted.limitSeconds} seconds, so the test may have reached the webhook. Look at the scenario's history, then send the test again."
    PostKind.NO_ANSWER ->
        "The connection closed after the test was sent (${posted.exception}), so the test may have reached the webhook. Look at the scenario's history, then send the test again."
    PostKind.OVERSIZED_REPLY ->
        "The webhook's answer was too large to read, so the test may have reached the webhook. Look at the scenario's history, then send the test again."
    PostKind.NO_RECEIPT ->
        "The webhook answered HTTP ${posted.status} without a receipt. Check that the scenario's Webhook response returns {\"ok\": true}, then send the test again."
    PostKind.GATEWAY_ERROR ->
        "A gateway answered HTTP ${posted.status}, so the test may have reached the webhook. Look at the scenario's history, then send the test again."
    PostKind.NOT_SENT -> "The test was not sent: ${notSentText(posted)}."
}

/** What Send a test answers for [posted]: the outcome word the page reads and the sentence to show. */
fun webhookTestView(posted: Posted): WebhookTestView {
    val outcome = when {
        posted.outcome == PostOutcome.DELIVERED -> WebhookTestOutcome.DELIVERED
        posted.outcome == PostOutcome.NOT_CONFIRMED -> WebhookTestOutcome.NOT_CONFIRMED
        posted.kind == PostKind.KEY_REFUSED -> WebhookTestOutcome.REFUSED
        else -> WebhookTestOutcome.FAILED
    }

    return WebhookTestView(outcome, testSentence(posted))
}
