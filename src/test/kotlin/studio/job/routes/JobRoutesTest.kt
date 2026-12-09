package io.github.clacy44.creative.studio.job.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.MAX_ACTIVE_JOBS
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.Workspace
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class JobRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val campaign = "summer-refresh"
    private val request: JsonObject = buildJsonObject { put("fake", true) }

    private suspend fun StudioApp.until(jobId: String, status: JobStatus): Job = withTimeout(10.seconds) {
        while (jobRunner.find(jobId)?.status != status)
            delay(10.milliseconds)

        jobRunner.find(jobId)!!
    }

    private fun StudioApp.fake(gate: CompletableDeferred<Unit>? = null, steps: Int = 0) =
        jobRunner.submit(JobKind.PRODUCE, campaign, request) { job ->
            repeat(steps) { job.emit("creativeDone", "Creative number ${it + 1} is done.", "composeAndCheck") }
            gate?.await()
            buildJsonObject { put("steps", steps) }
        }

    /** The frames of an event stream as (id, event, data) triples; comments are returned with event "comment". */
    private fun frames(text: String): List<Triple<String?, String, String>> = text
        .split("\n\n")
        .filter { it.isNotBlank() }
        .map { block ->
            val lines = block.lines()

            if (lines.all { it.startsWith(":") }) Triple(null, "comment", lines.first())
            else Triple(
                lines.firstOrNull { it.startsWith("id: ") }?.removePrefix("id: "),
                lines.firstOrNull { it.startsWith("event: ") }?.removePrefix("event: ") ?: "message",
                lines.firstOrNull { it.startsWith("data: ") }?.removePrefix("data: ") ?: ""
            )
        }

    @Test
    fun `a third job waits while two run, and starts when a place is free`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val gates = List(3) { CompletableDeferred<Unit>() }
        val jobs = gates.map { app.fake(it) }
        assertEquals(JobStatus.QUEUED, jobs[0].status, "submit answers with the queued job")
        app.until(jobs[0].id, JobStatus.RUNNING); app.until(jobs[1].id, JobStatus.RUNNING)
        delay(200.milliseconds)
        assertEquals(JobStatus.QUEUED, app.jobRunner.find(jobs[2].id)!!.status, "the third waits while two run")
        assertEquals(listOf("queued"), app.jobRunner.find(jobs[2].id)!!.events.map { it.type })
        gates[0].complete(Unit)
        app.until(jobs[0].id, JobStatus.SUCCEEDED)
        app.until(jobs[2].id, JobStatus.RUNNING)
        gates[1].complete(Unit); gates[2].complete(Unit)
        jobs.forEach { app.until(it.id, JobStatus.SUCCEEDED) }
        val done = app.jobRunner.find(jobs[2].id)!!
        assertEquals(listOf("queued", "started", "finished"), done.events.map { it.type })
        assertEquals(listOf(1, 2, 3), done.events.map { it.seq })
        assertEquals("3", app.jobs.get(jobs[2].id)!!.events.size.toString(), "the events are kept with the job on disk")
    }

    @Test
    fun `a slow fake job is cancelled and ends CANCELLED`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        var ran = 0
        val slow = app.jobRunner.submit(JobKind.GENERATE_HERO, campaign, request) { job ->
            ran++
            job.emit("providerCall", "Asking.")
            delay(60.seconds)
            null
        }
        app.until(slow.id, JobStatus.RUNNING)
        val cancelled = client.post("/api/jobs/${slow.id}/cancel")
        assertEquals(HttpStatusCode.OK, cancelled.status, cancelled.bodyAsText())
        val body = cancelled.bodyAsText().obj()
        assertEquals("cancelled", body.str("status"))
        assertEquals("cancelled", body.getValue("events").jsonArray.last().jsonObject.str("type"))
        assertNotNull(body["finishedAt"])
        assertEquals(JobStatus.CANCELLED, app.jobs.get(slow.id)!!.status, "and the file on disk says so")
        assertError(client.post("/api/jobs/${slow.id}/cancel"), HttpStatusCode.Conflict, "job_finished")
        assertError(client.post("/api/jobs/job_aaaaaaaaaaaa/cancel"), HttpStatusCode.NotFound, "not_found")
        assertError(client.post("/api/jobs/not-a-job/cancel"), HttpStatusCode.BadRequest, "bad_request")

        // A job that is still waiting for a place is canceled without ever running.
        val gates = List(2) { CompletableDeferred<Unit>() }
        val busy = gates.map { app.fake(it) }
        busy.forEach { app.until(it.id, JobStatus.RUNNING) }
        val waiting = app.jobRunner.submit(JobKind.EXPORT, campaign, request) { ran++; null }
        assertEquals("cancelled", client.post("/api/jobs/${waiting.id}/cancel").bodyAsText().obj().str("status"))
        assertEquals(JobStatus.CANCELLED, app.jobRunner.find(waiting.id)!!.status)
        gates.forEach { it.complete(Unit) }
        delay(200.milliseconds)
        assertEquals(1, ran, "the cancelled waiting job never ran")

        // A block with no suspension points sees the cancellation through the context.
        val loop = app.jobRunner.submit(JobKind.PRODUCE, campaign, request) { job -> while (!job.isCancelled) Thread.sleep(5); null }
        app.until(loop.id, JobStatus.RUNNING)
        assertEquals("cancelled", client.post("/api/jobs/${loop.id}/cancel").bodyAsText().obj().str("status"))
    }

    @Test
    fun `a job that throws ends FAILED with its message, and a finished job is fetched with all its events`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val job = app.jobRunner.submit(JobKind.PRODUCE, campaign, request) { it.emit("warning", "Careful."); throw JobFailure("the provider said no") }
        app.until(job.id, JobStatus.FAILED)
        val got = client.getJson("/api/jobs/${job.id}")
        assertEquals("failed", got.str("status"))
        assertEquals("the provider said no", got.str("error"))
        assertEquals(
            listOf("queued", "started", "warning", "failed"),
            got.getValue("events").jsonArray.map { it.jsonObject.str("type") }
        )
        assertError(client.get("/api/jobs/job_aaaaaaaaaaaa"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `an unexpected exception ends a job with a plain sentence, never its own message or a path of this machine`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val where = dir.resolve("workspace").toAbsolutePath().toString()
        val job = app.jobRunner.submit(JobKind.PRODUCE, campaign, request) {
            throw NoSuchFileException("$where/campaigns/x/secret.json")
        }
        app.until(job.id, JobStatus.FAILED)
        val body = client.get("/api/jobs/${job.id}").bodyAsText()
        assertEquals(
            "The job could not finish because of a problem on the server. The details are in the server log.",
            body.obj().str("error")
        )
        assertTrue(
            !body.contains("secret.json") && !body.contains(dir.fileName.toString()),
            "no part of the path reaches the client"
        )
        val file = withContext(Dispatchers.IO) { Files.readString(dir.resolve("workspace").resolve("jobs").resolve("${job.id}.json")) }
        assertTrue(!file.contains("secret.json"), "nor the job file")
        // A message a job writes about itself is cleaned of this machine's folders as well.
        val said = app.jobRunner.submit(JobKind.PRODUCE, campaign, request) { it.emit("warning", "Could not write $where/campaigns/x"); null }
        app.until(said.id, JobStatus.SUCCEEDED)
        val events = client.get("/api/jobs/${said.id}").bodyAsText()
        assertTrue(!events.contains(where) && events.contains("[workspace]"), events.take(400))
    }

    @Test
    fun `a job whose file cannot be written is refused and gives its place back`() = testApplication {
        // the workspace retries a move three times before it gives up
        val failures = AtomicInteger(4)
        val ws = Workspace(dir.resolve("failing")) { from, to ->
            if (failures.getAndDecrement() > 0)
                throw IOException("the disk is full")

            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
        val runner = JobRunner(JobStore(ws))
        val gate = CompletableDeferred<Unit>()
        assertFailsWith<IOException> { runner.submit(JobKind.PRODUCE, campaign, request) { gate.await(); null } }
        val admitted = List(MAX_ACTIVE_JOBS) {
            runner.submit(JobKind.PRODUCE, campaign, request) { gate.await(); null }
        }
        assertEquals(MAX_ACTIVE_JOBS, admitted.size, "all eight places were free after the failed one")
        assertEquals(
            "busy",
            assertFailsWith<ApiException> { runner.submit(JobKind.PRODUCE, campaign, request) { null } }.code
        )
        gate.complete(Unit)
        // The jobs write their files as they end; the test ends only when they have, so the folder can be removed.
        withTimeout(30.seconds) {
            while (admitted.any { runner.find(it.id)?.status?.isActive != false })
                delay(20.milliseconds)
        }
    }

    @Test
    fun `the events route replays from Last-Event-ID and ends with event end`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val job = app.fake(steps = 5)
        app.until(job.id, JobStatus.SUCCEEDED)
        val all = client.get("/api/jobs/${job.id}/events")
        assertEquals(HttpStatusCode.OK, all.status)
        assertTrue(all.headers["Content-Type"]!!.startsWith("text/event-stream"), all.headers["Content-Type"])
        val full = frames(all.bodyAsText()).filter { it.second != "comment" && it.third.isNotEmpty() }
        assertEquals(
            (1..8).map { it.toString() },
            full.dropLast(1).map { it.first },
            "queued, started, five steps, finished"
        )
        assertEquals(
            listOf("queued", "started") + List(5) { "creativeDone" } + "finished",
            full.dropLast(1).map { it.second }
        )
        assertEquals("end", full.last().second)
        assertEquals("succeeded", full.last().third.obj().str("status"))
        assertEquals(6, studioJson.decodeFromString<JobEvent>(full[5].third).seq)

        val resumed = frames(client.get("/api/jobs/${job.id}/events") { header("Last-Event-ID", "5") }.bodyAsText()).filter { it.second != "comment" && it.third.isNotEmpty() }
        assertEquals(listOf("6", "7", "8", null), resumed.map { it.first })
        assertEquals("end", resumed.last().second)
        val none = frames(client.get("/api/jobs/${job.id}/events") { header("Last-Event-ID", "8") }.bodyAsText()).filter { it.third.isNotEmpty() }
        assertEquals(listOf("end"), none.map { it.second })
        // A job on disk only, as after a restart, replays the same way.
        val restarted = JobRunner(app.jobs)
        assertEquals(8, restarted.find(job.id)!!.events.size)
        assertError(client.get("/api/jobs/job_aaaaaaaaaaaa/events"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a live stream sends events as they happen, a comment when it is quiet, and end when the job ends`() {
        val app = seededApp(dir)
        app.jobRunner.keepAliveMs = 150
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { studioModule(app) }.start(wait = false)
        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            val gate = CompletableDeferred<Unit>()
            val more = CompletableDeferred<Unit>()
            val job = app.jobRunner.submit(JobKind.PRODUCE, campaign, request) { ctx ->
                ctx.emit("stageStarted", "Starting.", "localize"); more.await(); ctx.emit("creativeDone", "One done.", "composeAndCheck"); gate.await(); null
            }
            val lines = LinkedBlockingQueue<String>()
            val reader = Thread {
                val http = HttpClient.newHttpClient()
                val response = http.send(
                    HttpRequest
                        .newBuilder(URI("http://127.0.0.1:$port/api/jobs/${job.id}/events"))
                        .header("Last-Event-ID", "1")
                        .build(),
                    HttpResponse.BodyHandlers.ofLines()
                )
                response.body().forEach { lines.put(it) }
                lines.put("<closed>")
            }.apply { isDaemon = true; start() }
            fun next(): String = lines.poll(10, TimeUnit.SECONDS) ?: error("no line within 10 seconds")
            fun nextUntil(wanted: String): List<String> = generateSequence { next() }.takeWhile { !it.startsWith(wanted) }.toList() + wanted
            nextUntil("id: 2")                       // "started" is the first event after Last-Event-ID 1
            nextUntil("id: 3")                       // the stage event, sent while the job is still running
            nextUntil(": keep-alive")                // nothing happens for a while: a comment keeps the connection open
            more.complete(Unit)
            nextUntil("id: 4")
            gate.complete(Unit)
            val rest = nextUntil("event: end")
            assertTrue(rest.any { it.startsWith("event: finished") }, rest.toString())
            assertEquals("<closed>", generateSequence { next() }.first { it == "<closed>" })
            reader.join(5_000)
        } finally {
            server.stop(0, 0)
        }
    }

    @Test
    fun `events are saved with the job every 20, and the campaign's list is newest first without events`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val gate = CompletableDeferred<Unit>()
        val job = app.fake(gate, steps = 45)
        app.until(job.id, JobStatus.RUNNING)
        withTimeout(10.seconds) { while (app.jobRunner.find(job.id)!!.events.size < 47) delay(10.milliseconds) }
        assertEquals(40, app.jobs.get(job.id)!!.events.size, "saved at the status change and again at 20 and 40 events")
        gate.complete(Unit)
        app.until(job.id, JobStatus.SUCCEEDED)
        assertEquals(48, app.jobs.get(job.id)!!.events.size)
        val second = app.fake(steps = 1)
        app.until(second.id, JobStatus.SUCCEEDED)
        val list = client.get("/api/campaigns/$campaign/jobs").bodyAsText().let { studioJson
            .parseToJsonElement(it)
            .jsonArray
            .map { j -> j.jsonObject } }
        assertEquals(listOf(second.id, job.id), list.map { it.str("id") })
        assertTrue(list.all { it.getValue("events").jsonArray.isEmpty() })
        assertEquals(HttpStatusCode.NotFound, client.get("/api/campaigns/no-such/jobs").status)
    }

    @Test
    fun `a job found running at start-up is marked failed`() {
        val app = seededApp(dir)
        val gate = CompletableDeferred<Unit>()
        val job = app.fake(gate)
        runBlocking { app.until(job.id, JobStatus.RUNNING) }
        val afterRestart = JobRunner(app.jobs)
        val stored = afterRestart.find(job.id)!!
        assertEquals(JobStatus.FAILED, stored.status)
        assertEquals("failed", stored.events.last().type)
        assertTrue(stored.error!!.contains("restarted"))
        gate.complete(Unit)
    }
}
