package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.delivery.model.CreativeDelivery
import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.DeliveryState
import io.github.clacy44.creative.studio.delivery.model.DeliveryView
import io.github.clacy44.creative.studio.delivery.model.Sent
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.nowIso
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The sentence of a creative that the ledger says was being sent when nothing was running: it may have been filed. */
const val INTERRUPTED_SENTENCE = "It was being sent when the delivery stopped; the webhook may have filed it."

/** What is added to the reason of a creative that may have been filed and whose approval was removed afterwards. */
const val APPROVAL_REMOVED_SENTENCE = "Its approval was removed since, so Retry will not send it again."

/** 409 delivery_off: no webhook is set, so there is nothing to test or to deliver to. */
const val DELIVERY_OFF_SENTENCE = "No delivery webhook is set. Save an address and a key in Settings first."

private const val NOTHING_TO_DELIVER_SENTENCE =
    "Nothing in this export can be delivered: no creative was approved when it was exported and still has its approval."

private const val DELIVERED_ALREADY_SENTENCE = "This export was delivered already."

private const val DELIVERY_RUNNING_SENTENCE = "A delivery of this export is already running."

private const val WEBHOOK_REMOVED_SENTENCE = "The delivery webhook was removed before the delivery started, so nothing was sent."

private const val EXPORT_GONE_SENTENCE = "The export is no longer there, so nothing was sent."

private const val NOTHING_LEFT_SENTENCE = "Nothing in this export can be delivered any more, so nothing was sent."

private const val LEDGER_SENTENCE =
    "The record of the delivery could not be saved, so the delivery stopped rather than risk sending twice."

private const val LEDGER_UNREADABLE_SENTENCE =
    "The record of this export's delivery cannot be read, or is not this export's, so nothing was sent."

private const val PICTURE_CHANGED_SENTENCE = "Not sent: the picture changed since the export."

private const val PICTURE_UNREADABLE_SENTENCE = "Not sent: the picture could not be read."

private const val PICTURE_OUTSIDE_SENTENCE = "Not sent: the picture is not inside the export."

/**
 * Why [item] of an export is held back, in a sentence; null when it can be delivered. Decided again at the start of every
 * delivery and whenever the view is read, so it follows the approvals:
 * 1. the export recorded it as approved (decided when the export was made, by the one rule of the seal);
 * 2. its review found nothing blocking (the check the scenario's own filter makes too);
 * 3. the approval on record now is for the revision that was exported.
 *
 * The third rule compares a revision number by itself, which nothing else does (a revision alone does not say the
 * creative is unchanged). It is allowed here only because it can hold a creative back and never lets one through: the
 * grant is [ExportItem.approved]. A later brand-kit save, which makes an approval stale for the creative as it is now,
 * does not hold an export that was drawn with the approved kit.
 */
fun heldReason(item: ExportItem, approvals: Map<String, Approval>): String? = when {
    !item.approved -> "Not approved when it was exported."
    item.worst == Status.BLOCKING -> "The review found a blocking problem."
    approvals[item.key]?.revision != item.revision -> "Its approval was removed, or given to a newer version, after this export."
    else -> null
}

/** "1 creative" or "3 creatives", with [noun] as the singular. */
private fun countOf(count: Int, noun: String): String = if (count == 1) "1 $noun" else "$count ${noun}s"

/** This record with [sent] as what [key] came to. */
private fun DeliveryRecord.withCreative(key: String, sent: Sent): DeliveryRecord = copy(creatives = creatives + (key to sent))

/** True when [sent] says a post may have been filed without a receipt: not confirmed, or being sent when things stopped. */
private fun mayBeFiled(sent: Sent?): Boolean = sent != null && (sent.state == SentState.NOT_CONFIRMED || sent.state == SentState.SENDING)

/** The sentence that asks for a person's choice: how many creatives, and whether the summary, may already be there. */
private fun confirmSentence(creatives: Int, summary: Boolean): String {
    val what = when {
        creatives > 0 && summary -> "${countOf(creatives, "creative")} and the summary"
        creatives > 0 -> countOf(creatives, "creative")
        else -> "The summary"
    }

    val again = if (creatives > 0 && summary || creatives > 1) "them" else "it"

    return "$what may already be in the scenario. Choose Retry to send $again again."
}

/** True for a name that is one plain segment of a path: letters, digits, "_", "-" and "." inside it, not a device name. */
private fun isPlainName(name: String): Boolean = plainName.matches(name) && !name.endsWith('.') && !isWindowsDeviceName(name)

private val plainName = Regex("[A-Za-z0-9_][A-Za-z0-9._-]*")

/** [bytes] in decimal megabytes, rounded up to a tenth, so that a picture over the cap never reads as the cap. */
private fun megabytes(bytes: Long): String = String.format(Locale.ROOT, "%.1f", ceil(bytes / 100_000.0) / 10.0)

/**
 * The delivery of exports to the webhook that is set: what the ledger (delivery.json beside export.json) says each
 * creative came to, what the page may be told of it, and the job that posts. Which creatives are held, and which wait, is
 * worked out when read, from the export's record, the approvals now and the ledger. It reads approvals and never writes
 * them. A delivery posts each creative that may be delivered, one at a time, writing "sending" to the ledger before the
 * post and what it came to after it (under [NonCancellable], so a cancel never loses a receipt in hand), and then the
 * summary once, only after every one of them has its receipt.
 */
class Delivery(
    private val exports: ExportStore,
    private val reviews: ReviewStore,
    private val workspace: Workspace,
    private val jobRunner: JobRunner,
    private val webhookSettings: WebhookSettings,
    private val webhookCall: WebhookCall,
    private val secrets: SecretSource
) {

    private val admission = Any()

    private fun ledgerPath(campaignId: String, exportId: String): Path = workspace.exportDir(campaignId, exportId).resolve("delivery.json")

    /**
     * The ledger of an export; an empty one when nothing was delivered yet. A file that cannot be read, or that names
     * another export than the folder it lies in (a folder copied by hand), is 409 delivery_record_unreadable: nothing is
     * sent on a record that cannot be trusted, and nothing is written to another export's folder.
     */
    fun readLedger(campaignId: String, exportId: String): DeliveryRecord {
        val read = try {
            workspace.readJson<DeliveryRecord>(ledgerPath(campaignId, exportId))
        } catch (e: IOException) {
            throw conflict("delivery_record_unreadable", LEDGER_UNREADABLE_SENTENCE)
        } catch (e: IllegalArgumentException) {
            throw conflict("delivery_record_unreadable", LEDGER_UNREADABLE_SENTENCE)
        }

        if (read != null && read.exportId != exportId)
            throw conflict("delivery_record_unreadable", LEDGER_UNREADABLE_SENTENCE)

        return read ?: DeliveryRecord(exportId)
    }

    /** Writes the ledger of [campaignId]'s export atomically (with a bucket, the bucket first); a failure is thrown. */
    fun writeLedger(campaignId: String, record: DeliveryRecord) = workspace.writeJsonAtomic(ledgerPath(campaignId, record.exportId), record)

    /** The id of a delivery job of [exportId] that is queued or running, or null. */
    private fun activeJobId(campaignId: String, exportId: String): String? = jobRunner.active(campaignId)
        .firstOrNull { it.kind == JobKind.DELIVER && it.request["exportId"]?.jsonPrimitive?.content == exportId }
        ?.id

    /**
     * Where the delivery of an export stands, for the page: every creative of the export in its order, held or waiting
     * as the approvals say now, and what the ledger records of the rest. A ledger entry that is "sending" is sending
     * while a delivery job of this export runs, and otherwise not confirmed (the delivery stopped in the middle of the
     * post, and the webhook may have filed it). A creative that has a receipt stays delivered whatever the approvals say;
     * one that failed or may have been filed keeps that state when its approval is removed afterwards (a person must still
     * see it), with the reason that a Retry will not send it. 404 for an export that does not exist.
     */
    fun view(campaignId: String, exportId: String): DeliveryView {
        val record = exports.get(campaignId, exportId) ?: throw notFound("There is no such export.")
        val approvals = reviews.approvals(campaignId)
        val ledger = readLedger(campaignId, exportId)
        val jobId = activeJobId(campaignId, exportId)
        val hook = webhookSettings.current()

        return DeliveryView(
            configured = hook != null,
            host = hook?.host,
            jobId = jobId,
            creatives = record.items.map { creativeOf(it, heldReason(it, approvals), ledger.creatives[it.key], jobId != null) },
            summary = summaryOf(ledger.summary, jobId != null)
        )
    }

    private fun creativeOf(item: ExportItem, held: String?, sent: Sent?, running: Boolean): CreativeDelivery {
        val key = item.key

        if (sent != null && sent.state == SentState.DELIVERED)
            return CreativeDelivery(key, DeliveryState.DELIVERED, host = sent.host, receipt = sent.receipt, at = sent.at)

        if (sent == null) {
            val state = if (held != null) DeliveryState.HELD else DeliveryState.WAITING

            return CreativeDelivery(key, state, reason = held)
        }

        if (sent.state == SentState.SENDING && running)
            return CreativeDelivery(key, DeliveryState.SENDING, host = sent.host, at = sent.at)

        val state = if (sent.state == SentState.FAILED) DeliveryState.FAILED else DeliveryState.NOT_CONFIRMED
        val reason = if (sent.state == SentState.SENDING) INTERRUPTED_SENTENCE else sent.reason
        val said = if (held != null) listOfNotNull(reason, APPROVAL_REMOVED_SENTENCE).joinToString(" ") else reason

        return CreativeDelivery(key, state, said, sent.host, at = sent.at)
    }

    private fun summaryOf(sent: Sent?, running: Boolean): DeliveryState = when {
        sent == null -> DeliveryState.WAITING
        sent.state == SentState.DELIVERED -> DeliveryState.DELIVERED
        sent.state == SentState.FAILED -> DeliveryState.FAILED
        sent.state == SentState.SENDING && running -> DeliveryState.WAITING
        else -> DeliveryState.NOT_CONFIRMED
    }

    /**
     * Queues the delivery of [exportId] as a job, for a person's click (or for the export that just finished). One at a
     * time for an export, decided under one lock with the submit: 409 delivery_off when no webhook is set, 404 for no
     * such export, 409 nothing_to_deliver when no creative may be delivered, 409 delivered_already when every creative
     * that may be delivered and the summary have their receipts, 409 delivery_running when a delivery of this export is
     * queued or running, 409 confirm_needed when the ledger holds a creative or the summary that may already have been
     * filed (not confirmed, or being sent when a delivery stopped) and the person has not [confirmed] sending it again, and
     * 429 busy when the job queue is full.
     */
    fun start(campaignId: String, exportId: String, confirmed: Boolean = false): Job = synchronized(admission) {
        if (webhookSettings.current() == null)
            throw conflict("delivery_off", DELIVERY_OFF_SENTENCE)

        val record = exports.get(campaignId, exportId) ?: throw notFound("There is no such export.")
        val approvals = reviews.approvals(campaignId)
        val deliverable = record.items.filter { heldReason(it, approvals) == null }

        if (deliverable.isEmpty())
            throw conflict("nothing_to_deliver", NOTHING_TO_DELIVER_SENTENCE)

        val ledger = readLedger(campaignId, exportId)
        val complete = deliverable.all { ledger.creatives[it.key]?.state == SentState.DELIVERED } &&
            ledger.summary?.state == SentState.DELIVERED

        if (complete)
            throw conflict("delivered_already", DELIVERED_ALREADY_SENTENCE)

        if (activeJobId(campaignId, exportId) != null)
            throw conflict("delivery_running", DELIVERY_RUNNING_SENTENCE)

        val creatives = deliverable.count { mayBeFiled(ledger.creatives[it.key]) }
        val summary = mayBeFiled(ledger.summary)

        if (!confirmed && (creatives > 0 || summary))
            throw conflict(
                "confirm_needed",
                confirmSentence(creatives, summary),
                buildJsonObject {
                    put("creatives", creatives)
                    put("summary", summary)
                }
            )

        jobRunner.submit(JobKind.DELIVER, campaignId, buildJsonObject { put("exportId", exportId) }) { context ->
            deliver(context, campaignId, exportId)
        }
    }

    /**
     * Called when an export has finished, whole and not cancelled: queues its delivery while a webhook is set. Returns at
     * once, saying nothing, when no webhook is set or no creative of the export may be delivered; any other refusal of
     * [start] (the queue is full, the webhook was removed a moment ago) is thrown for the export to tell as a warning.
     * Nothing a delivery does can change the export.
     */
    fun afterExport(campaignId: String, exportId: String) {
        if (webhookSettings.current() == null)
            return

        try {
            start(campaignId, exportId)
        } catch (e: ApiException) {
            if (e.code != "nothing_to_deliver")
                throw e
        }
    }

    /** Writes [ledger]; a write that fails stops the delivery, because the next post could not be told from a repeat. */
    private fun save(campaignId: String, ledger: DeliveryRecord) {
        try {
            writeLedger(campaignId, ledger)
        } catch (e: IOException) {
            serverLog.warn("The delivery record could not be written ({}).", e.javaClass.simpleName)
            throw JobFailure(LEDGER_SENTENCE)
        } catch (e: RuntimeException) {
            serverLog.warn("The delivery record could not be written ({}).", e.javaClass.simpleName)
            throw JobFailure(LEDGER_SENTENCE)
        }
    }

    /** The data of a creative event: the key and its place in the delivery, and the reason when it was not delivered. */
    private fun creativeData(key: String, index: Int, total: Int, reason: String? = null): JsonObject = buildJsonObject {
        put("key", key)

        if (reason != null)
            put("reason", reason)

        put("index", index)
        put("total", total)
    }

    /**
     * The file of [relative] inside the export's folder, or null when it is not a plain path of the export: each segment
     * must be a plain name by the workspace's own segment rules (letters, digits, "_", "-" and "." inside it, not starting
     * with a dot, not ending with one, not a Windows device name), except the workspace's cap of 100 characters, which is
     * left out on purpose: an export's file name holds the campaign, the product, the format, the size and the locale and
     * can be longer. The result must lie inside the folder.
     */
    private fun fileOf(campaignId: String, exportId: String, relative: String): Path? = try {
        val folder = workspace.exportDir(campaignId, exportId).normalize()
        val parts = relative.split('/')

        if (parts.all(::isPlainName))
            parts.fold(folder) { parent, name -> parent.resolve(name) }.normalize().takeIf { it.startsWith(folder) }
        else
            null
    } catch (e: IllegalArgumentException) {
        null
    }

    /**
     * The picture of [item]: its bytes, or the reason in the studio's words that it cannot be sent. It must be a file of the
     * export, of the size the export recorded for it, and no larger than a webhook call carries.
     */
    private suspend fun pictureOf(campaignId: String, exportId: String, item: ExportItem): Pair<ByteArray?, String?> {
        val file = fileOf(campaignId, exportId, item.file) ?: return null to PICTURE_OUTSIDE_SENTENCE

        return try {
            withContext(Dispatchers.IO) {
                val size = Files.size(file)

                if (size != item.bytes)
                    return@withContext null to PICTURE_CHANGED_SENTENCE

                if (size > MAX_PICTURE_BYTES)
                    return@withContext null to
                        "Not sent: the picture is ${megabytes(size)} MB, over the 3.5 MB a webhook call can carry. Export it as JPEG to deliver it."

                val bytes = Files.readAllBytes(file)

                if (bytes.size.toLong() == item.bytes)
                    bytes to null
                else
                    null to PICTURE_CHANGED_SENTENCE
            }
        } catch (e: IOException) {
            serverLog.warn("A picture of an export could not be read ({}).", e.javaClass.simpleName)
            null to PICTURE_UNREADABLE_SENTENCE
        }
    }

    /**
     * The job: posts each creative that may be delivered and has no receipt yet, then the summary, and tells what it
     * did in events of the types the progress card counts. It reads the webhook once, when it starts, so removing the
     * webhook stops a delivery that is still queued and a running one keeps its address until it ends or is cancelled.
     * Before each post the rule of what may be sent is asked again, with the approvals as they are then: a creative that
     * is held by then is not posted and nothing is written to the ledger for it. A creative that may have been filed
     * without a receipt, or a key that was refused, stops the delivery; any other failure goes on to the next creative; the
     * summary is not sent unless every creative that may still be delivered has its receipt. The counts of the summary, of
     * the result and of the failure sentence are taken from the ledger, and one line with them is logged when the run ends.
     */
    private suspend fun deliver(context: JobContext, campaignId: String, exportId: String): JsonObject {
        val hook = webhookSettings.current() ?: throw JobFailure(WEBHOOK_REMOVED_SENTENCE)
        val record = exports.get(campaignId, exportId) ?: throw JobFailure(EXPORT_GONE_SENTENCE)
        val candidates = record.items.filter { heldReason(it, reviews.approvals(campaignId)) == null }

        if (candidates.isEmpty())
            throw JobFailure(NOTHING_LEFT_SENTENCE)

        val posting = Posting(readLedger(campaignId, exportId))

        try {
            context.emit("stageStarted", "Delivering ${countOf(candidates.size, "approved creative")}; ${record.items.size - candidates.size} held back.", "deliver")
            postCreatives(context, campaignId, exportId, record, candidates, hook, posting)
            val counts = countsOf(record.items, candidates, posting.ledger, reviews.approvals(campaignId), posting.attempted)

            if (counts.missing > 0)
                throw JobFailure(failureSentence(posting, counts, candidates.size))

            if (counts.sent == 0)
                throw JobFailure(NOTHING_LEFT_SENTENCE)

            if (posting.ledger.summary?.state != SentState.DELIVERED)
                sendSummary(context, campaignId, record, counts, hook, posting.ledger)

            return buildJsonObject {
                put("delivered", counts.sent)
                put("held", counts.held)
            }
        } finally {
            logRun(campaignId, exportId, record, candidates, posting)
        }
    }

    /**
     * The one line that says how a delivery that left something undone ended. When an answer stopped it, the line says where
     * and why and then how many creatives were delivered and how many were never sent, leaving out a part that is zero. When
     * it went on to the end, it says how many were not delivered and why the first was not.
     */
    private fun failureSentence(posting: Posting, counts: DeliveryCounts, total: Int): String {
        val stoppedAt = posting.stoppedAt

        if (stoppedAt == null) {
            val verb = if (counts.missing == 1) "was" else "were"

            return "${counts.missing} of ${countOf(total, "creative")} $verb not delivered. ${posting.firstProblem.orEmpty()}"
        }

        val tail = listOfNotNull(
            if (counts.done > 0) "${counts.done} of $total delivered" else null,
            if (counts.notSent > 0) "${counts.notSent} not sent" else null
        ).joinToString("; ")

        return "Delivery stopped at $stoppedAt: ${posting.stoppedBecause.orEmpty()}" + if (tail.isEmpty()) "" else " $tail."
    }

    /** The one line of a run: the counts, with the creatives that were never tried counted apart, and no host. */
    private fun logRun(campaignId: String, exportId: String, record: ExportRecord, candidates: List<ExportItem>, posting: Posting) {
        try {
            val counts = countsOf(record.items, candidates, posting.ledger, reviews.approvals(campaignId), posting.attempted)
            serverLog.info(
                "Delivery {}: {} delivered, {} held, {} not delivered, {} not sent.",
                exportId,
                counts.sent,
                counts.held,
                counts.missing - counts.notSent,
                counts.notSent
            )
        } catch (e: Exception) {
            serverLog.warn("The counts of a delivery could not be logged ({}).", e.javaClass.simpleName)
        }
    }

    /**
     * Posts the [candidates] one after another, each after the rule is asked again. [posting] holds what it has done, the
     * ledger as last written first of all, so that the caller sees it whatever happens.
     */
    private suspend fun postCreatives(
        context: JobContext,
        campaignId: String,
        exportId: String,
        record: ExportRecord,
        candidates: List<ExportItem>,
        hook: Webhook,
        posting: Posting
    ) {
        val total = candidates.size

        for ((position, item) in candidates.withIndex()) {
            context.ensureActive()
            val index = position + 1

            if (posting.ledger.creatives[item.key]?.state == SentState.DELIVERED) {
                context.emit("creativeDone", "${item.key} was delivered earlier.", "deliver", creativeData(item.key, index, total))
                continue
            }

            val heldNow = heldReason(item, reviews.approvals(campaignId))

            if (heldNow != null) {
                context.emit("warning", "${item.key} was held back: $heldNow", "deliver", creativeData(item.key, index, total, heldNow))
                continue
            }

            posting.attempted += item.key
            val (picture, unsendable) = pictureOf(campaignId, exportId, item)
            var posted: Posted? = null

            if (picture != null) {
                posting.ledger = posting.ledger.withCreative(item.key, Sent(SentState.SENDING, hook.host, nowIso()))
                save(campaignId, posting.ledger)
                posted = webhookCall.post(hook, creativeExported(record, item, picture).toJson(), "driveFileId", "$exportId ${item.key}")
            }

            val sent = if (posted != null) sentOf(posted, hook) else Sent(SentState.FAILED, hook.host, nowIso(), reason = unsendable)
            posting.ledger = posting.ledger.withCreative(item.key, sent)
            saveOutcome(campaignId, posting.ledger, sent, "${item.key} was delivered")

            if (sent.state == SentState.DELIVERED)
                context.emit("creativeDone", "Delivered ${item.key}.", "deliver", creativeData(item.key, index, total))
            else {
                val reason = sent.reason.orEmpty()
                posting.firstProblem = posting.firstProblem ?: reason
                context.emit(
                    "creativeFailed",
                    "${item.key} was not delivered: $reason",
                    "deliver",
                    creativeData(item.key, index, total, reason)
                )
            }

            if (posted != null && posted.stops) {
                posting.stoppedAt = item.key
                posting.stoppedBecause = sent.reason.orEmpty()
                break
            }
        }
    }

    /**
     * Writes the outcome of a post under [NonCancellable], so that a receipt in hand is never lost to a cancel. When the
     * record cannot be saved and the post was delivered, the failure names it ([what], "... was delivered"), since the
     * ledger then says it may not have been.
     */
    private suspend fun saveOutcome(campaignId: String, ledger: DeliveryRecord, sent: Sent, what: String) {
        try {
            withContext(NonCancellable) { save(campaignId, ledger) }
        } catch (e: JobFailure) {
            if (sent.state == SentState.DELIVERED)
                throw JobFailure("$what, but its record could not be saved, so the delivery stopped rather than risk sending twice.")

            throw e
        }
    }

    /**
     * The outcome as the ledger keeps it. A receipt is kept only when the redaction of the held values leaves it as it is,
     * so that no piece of the key or the secret path can reach the ledger or the page by way of a receiver's answer; the
     * post still counts as delivered.
     */
    private fun sentOf(posted: Posted, hook: Webhook): Sent = when (posted.outcome) {
        PostOutcome.DELIVERED -> Sent(SentState.DELIVERED, hook.host, nowIso(), receipt = posted.receipt?.takeIf { isClean(it) })
        PostOutcome.FAILED -> Sent(SentState.FAILED, hook.host, nowIso(), reason = deliverySentence(posted))
        PostOutcome.NOT_CONFIRMED -> Sent(SentState.NOT_CONFIRMED, hook.host, nowIso(), reason = deliverySentence(posted))
    }

    private fun isClean(text: String): Boolean = redactConfigured(text, secrets.secretValues()) == text

    /** Posts the summary once, after every creative has its receipt; a summary that is not delivered fails the job. */
    private suspend fun sendSummary(
        context: JobContext,
        campaignId: String,
        record: ExportRecord,
        counts: DeliveryCounts,
        hook: Webhook,
        before: DeliveryRecord
    ) {
        context.ensureActive()
        context.emit("stageStarted", "Sending the summary.", "summary")
        val sending = before.copy(summary = Sent(SentState.SENDING, hook.host, nowIso()))
        save(campaignId, sending)

        val body = exportFinished(record, counts.sent, counts.held) { redactConfigured(it, secrets.secretValues()) }.toJson()
        val posted = webhookCall.post(hook, body, "ok", "${record.id} summary")
        val outcome = sentOf(posted, hook)
        saveOutcome(campaignId, sending.copy(summary = outcome), outcome, "The summary was delivered")

        if (outcome.state != SentState.DELIVERED)
            throw JobFailure("The summary was not delivered. ${outcome.reason.orEmpty()}")

        context.emit("stageFinished", "Summary sent.", "summary")
    }
}
