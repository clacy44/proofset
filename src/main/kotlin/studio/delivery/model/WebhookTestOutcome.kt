package io.github.clacy44.creative.studio.delivery.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What Send a test came to: the webhook answered with a receipt, may have received the test without saying so, refused
 * the key, or did not take the test.
 */
@Serializable
enum class WebhookTestOutcome {
    @SerialName("delivered") DELIVERED,
    @SerialName("notConfirmed") NOT_CONFIRMED,
    @SerialName("refused") REFUSED,
    @SerialName("failed") FAILED,
}
