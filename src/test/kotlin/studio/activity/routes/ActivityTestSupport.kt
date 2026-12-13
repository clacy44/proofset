package io.github.clacy44.creative.studio.activity.routes

import io.github.clacy44.creative.studio.activity.model.ActivityPage
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.BriefFields
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioJson
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The campaign the tests of the feed put their jobs under. */
internal const val CAMPAIGN = "alpha-camp"

private const val STAMP = "2026-01-01T00:00:00Z"

/** The request every fake job carries. */
internal val fakeRequest: JsonObject = buildJsonObject { put("fake", true) }

/** Writes a campaign with one product, alpha, so that a picture job has a subject to name. */
internal fun StudioApp.writeCampaign(id: String = CAMPAIGN, name: String = "Alpha Campaign") = campaigns.write(
    Campaign(
        id = id,
        name = name,
        brandId = "larkwell",
        brief = BriefFields(
            market = Market("Mexico", "es-MX"),
            audience = "Adults who like tests",
            message = "Test everything",
            products = listOf(Product("alpha", "Alpha", "The first product"))
        ),
        formatIds = listOf("social-square"),
        createdAt = STAMP,
        updatedAt = STAMP
    )
)

/** A job that is held open: it has emitted its events and then waits until [release] is called. */
internal class GatedJob(
    val id: String,
    private val gate: CompletableDeferred<Unit>,
    private val emitted: CompletableDeferred<Unit>
) {

    /** Returns once the job is running and has emitted all its events. */
    suspend fun awaitEmitted() = withTimeout(10.seconds) { emitted.await() }

    /** Lets the job end. */
    fun release() {
        gate.complete(Unit)
    }
}

/** Queues a job that emits [steps] events and then waits for its gate; the studio runs two jobs at once. */
internal fun StudioApp.gatedJob(
    campaignId: String = CAMPAIGN,
    kind: JobKind = JobKind.PRODUCE,
    request: JsonObject = fakeRequest,
    steps: Int = 0
): GatedJob {
    val gate = CompletableDeferred<Unit>()
    val emitted = CompletableDeferred<Unit>()
    val job = jobRunner.submit(kind, campaignId, request) { ctx ->
        repeat(steps) { ctx.emit("creativeDone", "Creative number ${it + 1} is done.", "composeAndCheck") }
        emitted.complete(Unit)
        gate.await()
        null
    }

    return GatedJob(job.id, gate, emitted)
}

/** Returns once the job has ended and its file says so. */
internal suspend fun StudioApp.finished(jobId: String) {
    withTimeout(10.seconds) { jobRunner.watch(jobId, Int.MAX_VALUE) { } }
}

/** A job that ended at [finishedAt], as its file holds it, with one event. */
internal fun endedJob(
    number: Int,
    finishedAt: Instant,
    campaignId: String = CAMPAIGN,
    status: JobStatus = JobStatus.SUCCEEDED,
    error: String? = null
) = Job(
    id = "job_" + number.toString().padStart(12, '0'),
    kind = JobKind.PRODUCE,
    campaignId = campaignId,
    status = status,
    request = fakeRequest,
    createdAt = finishedAt.minus(1, ChronoUnit.MINUTES).toString(),
    finishedAt = finishedAt.toString(),
    events = listOf(JobEvent(1, finishedAt.toString(), "finished", null, "The job finished.")),
    error = error
)

/** The feed as the page reads it; [query] is the text after the path, such as "?since=...". */
internal suspend fun HttpClient.activityPage(query: String = ""): ActivityPage {
    val response = get("/api/activity$query")
    val text = response.bodyAsText()
    assertEquals(HttpStatusCode.OK, response.status, text)

    return studioJson.decodeFromString<ActivityPage>(text)
}

/** The body of a call that marks jobs. */
internal fun idsBody(vararg ids: String): String = buildJsonObject {
    put("jobIds", JsonArray(ids.map { JsonPrimitive(it) }))
}.toString()
