package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.keys.KEY_ONE
import io.github.clacy44.creative.studio.keys.KEY_TWO
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.model.JobKind
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.store.JobStore
import io.github.clacy44.creative.studio.store.seedIfNeeded
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

/**
 * Text a person types is not stored with a key in it: a hero prompt that holds a key is refused, and a job's request
 * passes the scrub that its events pass.
 */
class StoredRequestKeyTest {
    @TempDir
    lateinit var dir: Path

    private fun jobFiles(root: Path): List<Path> = root.resolve("jobs").let { if (Files.isDirectory(it)) Files.list(it).use { s -> s.toList() } else emptyList() }

    @Test
    fun `a hero prompt that holds a key of the studio, current or replaced, is refused as the other typed texts are, and no job is queued`() = testApplication {
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(dir.resolve("settings/.env"), "GEMINI_API_KEY=$KEY_ONE\n"),
            renderer = true
        )
        val app = studio.app
        seedIfNeeded(app)
        application { studioModule(app) }
        studio.store.save(ProviderKey.GEMINI, KEY_TWO)
        val before = jobFiles(app.workspace.root).size
        for (typed in listOf("a warm kitchen, key $KEY_TWO on the table", "the old key $KEY_ONE", "AIzaSyFAKE0123456789abcdefghijklmnop")) {
            val refused = assertError(
                client.postJson("/api/campaigns/$GOLDEN/generations", "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"gemini\",\"creativePrompt\":\"$typed\"}"),
                HttpStatusCode.BadRequest, "bad_request"
            )
            assertEquals("The \"creativePrompt\" holds something that looks like a secret key.", refused.str("message"))
            assertNoPiece(refused.toString(), "the refusal", KEY_ONE, KEY_TWO)
        }
        assertEquals(before, jobFiles(app.workspace.root).size, "no job was queued")
        assertTrue(studio.recorder.generators.isEmpty(), "and no provider object was built")
    }

    @Test
    fun `what a job's request quotes is passed through the scrub of its events, in the job it returns, the one it serves and the file it saves`() {
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(dir.resolve("settings/.env"), "GEMINI_API_KEY=$KEY_ONE\n"),
            renderer = true
        )
        val app = studio.app
        val jobs = SupervisorJob()
        val runner = JobRunner(
            JobStore(app.workspace),
            CoroutineScope(jobs + Dispatchers.Default),
            scrub = { redactConfigured(it, app.secretValues()) }
        )
        val request = buildJsonObject { put("note", "kept as typed: $KEY_ONE, and more"); put("count", 2) }
        val queued = runner.submit(JobKind.GENERATE_HERO, GOLDEN, request) { null }
        // The job runs on after submit: it is over before its file is read, so no save races the read or the removal of
        // the temporary folder.
        runBlocking { withTimeout(10.seconds) { jobs.children.forEach { it.join() } } }
        val shown = listOf(
            queued.request.toString(),
            runner.find(queued.id)!!.request.toString(),
            Files.readString(app.workspace.root.resolve("jobs").resolve("${queued.id}.json"))
        )
        for (text in shown) assertNoPiece(text, "the request of the job", KEY_ONE)
        assertEquals("kept as typed: [key removed], and more", queued.request["note"]!!.toString().trim('"'))
        assertEquals(2, queued.request["count"].toString().toInt(), "a number is not changed")
    }
}
