package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.streams.asSequence
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory

private const val KEY_ONE_PATH = STUB_PATH

private const val KEY_TWO_PATH = "/other/Bn4kP8zQw2xE6rTy1uHj9cLa"

/** What a whole session of the webhook left: the jobs it ran, every answer it was given, and the stubs it posted to. */
private class Session(
    val jobIds: MutableList<String> = mutableListOf(),
    val answers: MutableList<String> = mutableListOf(),
    val errors: MutableList<String> = mutableListOf(),
    val stubs: MutableList<WebhookStub> = mutableListOf()
)

/**
 * The sweep of everything that could hold the webhook's key or the secret part of its address: the log, every answer, the
 * stored jobs and their events, and every file of the workspace, after a session that saves, replaces and removes the
 * webhook, refuses a save, tests, meets each answer of the table, an unreachable host, a time-out and a
 * cancel.
 */
class DeliveryLeakTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = Stubs()

    private val logs = CapturedLogs()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private val settingsUrl = "/api/settings/delivery"

    private fun body(address: String, key: String) = """{"address":"$address","key":"$key"}"""

    private suspend fun Session.see(response: HttpResponse): String {
        val text = response.bodyAsText()
        answers += text

        if (response.status.value >= 400)
            errors += text

        return text
    }

    private suspend fun StudioTestApplication.deliver(app: StudioApp, session: Session, exportId: String): String {
        app.makeFixtureExport(FixtureCreative("one"), id = exportId)
        val jobId = session.see(client.post("/api/campaigns/$FIXTURE_CAMPAIGN/exports/$exportId/delivery")).obj().str("jobId")
        session.jobIds += jobId
        app.awaitJob(jobId)
        session.see(client.get("/api/campaigns/$FIXTURE_CAMPAIGN/exports/$exportId/delivery"))

        return jobId
    }

    private suspend fun StudioTestApplication.session(app: StudioApp): Session {
        val session = Session()
        val first = stubs.receiving()
        val second = stubs.receiving()
        session.stubs += listOf(first, second)

        session.see(client.putJson(settingsUrl, body(first.baseUrl + KEY_ONE_PATH, TEST_HOOK_KEY)))
        session.see(client.putJson(settingsUrl, body(second.baseUrl + KEY_TWO_PATH, TEST_HOOK_KEY_TWO)))
        session.see(client.putJson(settingsUrl, body(first.baseUrl + "/short", TEST_HOOK_KEY)))
        session.see(client.post("$settingsUrl/test"))
        session.see(client.get(settingsUrl))

        val rows = listOf(
            HttpReply(200, "Accepted"),
            HttpReply(401, "no"),
            HttpReply(503, "no"),
            HttpReply(200, "{}"),
            HttpReply(0, ""),
            HttpReply(404, "no")
        )
        var number = 10

        for (round in 0 until 2) {
            val good = stubs.receiving()
            session.stubs += good
            app.useWebhook(good)
            deliver(app, session, "exp_%012d".format(number++))

            for (reply in rows) {
                val stub = stubs.replying(reply)
                session.stubs += stub
                app.useWebhook(stub)
                deliver(app, session, "exp_%012d".format(number++))
            }
        }

        app.webhookSettings.save(deadHook().address.toString(), TEST_HOOK_KEY)
        deliver(app, session, "exp_%012d".format(number++))

        HoldingServer().use { holding ->
            app.webhookSettings.save(holding.baseUrl + KEY_ONE_PATH, TEST_HOOK_KEY)
            deliver(app, session, "exp_%012d".format(number++))
        }

        HoldingServer().use { holding ->
            app.webhookSettings.save(holding.baseUrl + KEY_ONE_PATH, TEST_HOOK_KEY)
            val exportId = "exp_%012d".format(number++)
            app.makeFixtureExport(FixtureCreative("one"), id = exportId)
            val jobId = session.see(client.post("/api/campaigns/$FIXTURE_CAMPAIGN/exports/$exportId/delivery")).obj().str("jobId")
            session.jobIds += jobId
            assertTrue(holding.awaitRequests(1, 10.seconds))
            app.jobRunner.cancel(jobId)
            app.awaitJob(jobId)
        }

        session.see(client.delete(settingsUrl))
        session.see(client.post("$settingsUrl/test"))
        session.see(client.post("/api/campaigns/$FIXTURE_CAMPAIGN/exports/exp_000000000010/delivery"))

        return session
    }

    private fun studio() = keyedStudio(dir, webhookCall = WebhookCall(callTimeout = 1.seconds, testTimeout = 1.seconds, wait = {})).app

    @Test
    fun `no log line of a whole session holds the key, the path, a piece of either, or the host`() = testApplication {
        val app = studio()
        application { studioModule(app) }

        session(app)

        val lines = logs.messages.toSet()
        assertTrue(lines.size > 20, "control: more than 20 distinct lines were captured, ${lines.size}")
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_HOOK_KEY_TWO, TEST_TOKEN, TEST_TOKEN_TWO)
        assertFalse("127.0.0.1" in logs.text, "no host in the log")
        LoggerFactory.getLogger("studio").info("a planted line with $TEST_HOOK_KEY in it")
        assertFailsWith<AssertionError>("control: the scan flags a planted line") {
            assertNoPiece(logs.text, "the log", TEST_HOOK_KEY)
        }
    }

    private fun jsonFilesUnder(root: Path): Map<Path, String> = Files.walk(root).use { walk ->
        walk.asSequence().filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }.associateWith { Files.readString(it) }
    }

    @Test
    fun `no answer, stored job, event stream or file of the workspace holds the key or the path, and the jobs and the errors name no host`() = testApplication {
        val app = studio()
        application { studioModule(app) }

        val session = session(app)

        val jobTexts = session.jobIds.flatMap { id ->
            val job = client.get("/api/jobs/$id").bodyAsText()
            val events = withTimeout(10.seconds) { client.get("/api/jobs/$id/events").bodyAsText() }
            listOf(job, events)
        }
        val files = jsonFilesUnder(app.workspace.root)
        val jobFiles = files.filterKeys { "jobs" in it.toString().replace('\\', '/').split('/') }.values.toList()
        val exportFiles = files.filterKeys { it.fileName.toString() == "export.json" }.values.toList()
        assertTrue(session.jobIds.size > 15 && jobTexts.size == 2 * session.jobIds.size)
        assertTrue(jobFiles.size >= session.jobIds.size, "the stored jobs were found")
        assertTrue(files.keys.any { it.fileName.toString() == "delivery.json" }, "the ledgers were found")

        val everything = session.answers + jobTexts + files.values

        for ((position, text) in everything.withIndex())
            assertNoPiece(text, "item $position", TEST_HOOK_KEY, TEST_HOOK_KEY_TWO, TEST_TOKEN, TEST_TOKEN_TWO)

        for (text in jobTexts + jobFiles + exportFiles + session.errors)
            assertFalse("127.0.0.1" in text, "no host in a job, an export record or an error")

        val sent = session.stubs.flatMap { it.received }
        assertTrue(sent.isNotEmpty() && sent.all { it.header("x-make-apikey").single() in setOf(TEST_HOOK_KEY, TEST_HOOK_KEY_TWO) })
        assertFailsWith<AssertionError>("control: the scan flags a planted file") {
            assertNoPiece("""{"planted":"$TEST_HOOK_KEY"}""", "a planted file", TEST_HOOK_KEY)
        }
        assertEquals(TEST_HOOK_KEY, sent.first { it.header("x-make-apikey").single() == TEST_HOOK_KEY }.header("x-make-apikey").single(), "control: the receiver did get the key")
    }
}
