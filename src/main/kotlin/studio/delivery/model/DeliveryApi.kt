package io.github.clacy44.creative.studio.delivery.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the settings say about the delivery webhook: whether one is set, and its [host] (with the port when it is not the
 * scheme's default; absent when none is set). There is no field that holds the address's path, the key, a part of
 * either, a length or a digest: both are write-only. [editable] is false when [lockedReason] says why the studio cannot
 * change settings. A field with no value is left out of the answer, as in every view of the studio.
 */
@Serializable
data class DeliverySettingsView(
    val configured: Boolean,
    val host: String? = null,
    val editable: Boolean,
    val lockedReason: String? = null
)

/** The answer of POST /api/settings/delivery/test: the [outcome] word and the [sentence] to show beside the button. */
@Serializable
data class WebhookTestView(
    val outcome: WebhookTestOutcome,
    val sentence: String
)

/**
 * The body of PUT /api/settings/delivery. The text form hides both fields, so that no log line or message built from the
 * object can hold the address or the key.
 */
@Serializable
class SaveWebhookRequest(
    val address: String,
    val key: String
) {

    override fun toString() = "SaveWebhookRequest(address=[hidden], key=[hidden])"
}

/** What the ledger records of one post: it was sent, and what its latest answer came to. */
@Serializable
enum class SentState {
    @SerialName("sending") SENDING,
    @SerialName("delivered") DELIVERED,
    @SerialName("failed") FAILED,
    @SerialName("notConfirmed") NOT_CONFIRMED,
}

/**
 * What the latest post of one creative (or of the summary) came to: its [state], the [host] it went to (so that a later
 * change of webhook still shows it), when ([at]), the [receipt] token when the answer had a clean one, and the studio's
 * own [reason] sentence. There is no address, no key and no reply text in it.
 */
@Serializable
data class Sent(
    val state: SentState,
    val host: String,
    val at: String,
    val receipt: String? = null,
    val reason: String? = null
)

/**
 * delivery.json, beside export.json: what each creative of the export [exportId] came to ([creatives], by key) and what
 * the summary did, written after each post and before the next.
 */
@Serializable
data class DeliveryRecord(
    val exportId: String,
    val creatives: Map<String, Sent> = emptyMap(),
    val summary: Sent? = null
)

/** What the page shows of one creative or of the summary of an export. */
@Serializable
enum class DeliveryState {
    @SerialName("waiting") WAITING,
    @SerialName("delivered") DELIVERED,
    @SerialName("held") HELD,
    @SerialName("failed") FAILED,
    @SerialName("notConfirmed") NOT_CONFIRMED,
    @SerialName("sending") SENDING,
}

/**
 * One creative of an export as the delivery stands: its [key], its [state], the sentence for it ([reason], for a held,
 * failed or not confirmed creative), the [host] it went to, its [receipt] and when ([at]).
 */
@Serializable
data class CreativeDelivery(
    val key: String,
    val state: DeliveryState,
    val reason: String? = null,
    val host: String? = null,
    val receipt: String? = null,
    val at: String? = null
)

/**
 * GET /api/campaigns/{cid}/exports/{exportId}/delivery. [configured] and [host] are the webhook set now; [jobId] is a
 * delivery job of this export that is queued or running; [creatives] are all the creatives of the export, in its order;
 * [summary] is the state of the summary (waiting, delivered, failed or notConfirmed).
 */
@Serializable
data class DeliveryView(
    val configured: Boolean,
    val host: String? = null,
    val jobId: String? = null,
    val creatives: List<CreativeDelivery>,
    val summary: DeliveryState
)

/** The 202 answer of POST /api/campaigns/{cid}/exports/{exportId}/delivery: the job to watch. */
@Serializable
data class DeliveryStarted(val jobId: String)

/**
 * The optional body of POST /api/campaigns/{cid}/exports/{exportId}/delivery: [confirmed] says that a person chose to send
 * again what may already have been filed. Without it such a delivery is refused with 409 confirm_needed.
 */
@Serializable
data class DeliveryConfirmation(val confirmed: Boolean = false)
