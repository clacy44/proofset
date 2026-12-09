package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.design.DESIGN_FORMATS
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.request.delete
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * A job holds one key from the moment it is accepted, and a key changed or removed while studios build and run never
 * ends in an exception that is not a refusal.
 */
@Tag("slow")
class KeyChangeDuringJobTest {
    @TempDir
    lateinit var dir: Path

    private fun key() = """{"key":"$KEY_TWO"}"""

    /**
     * A studio over the real renderer and the examples, whose Gemini key is saved to its own settings file, whose
     * writer waits for [gate] and whose factories record their key.
     */
    private fun studioWithWriter(gate: CompletableDeferred<Unit>, picture: (GeneratorName) -> Unit = {}): KeyedStudio {
        val scripted = ScriptedGemini { _, input, _ ->
            gate.await()
            goodAnswerFor(input)
        }
        return keyedStudio(
            dir, settingsFile = settingsFileWith(dir.resolve("settings/.env"), "GEMINI_API_KEY=$KEY_ONE\n"), renderer = true, examples = photographExamples,
            generator = { name, _ -> picture(name); if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else FakeGenerator(id = name.flag) },
            writer = { _, model, thinking -> GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> scripted.send(body) }.textClient()) }
        )
    }

    @Test
    fun `a production keeps the key it was accepted with for its writer, locator, looker and pictures, and the next production gets the new key`() = testApplication {
        val gate = CompletableDeferred<Unit>()
        val studio = studioWithWriter(gate)
        val app = studio.app
        seedIfNeeded(app)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val body = "{$DESIGN_FORMATS,\"provider\":\"gemini\"}"
        val first = client.startedProduction(GOLDEN, body)
        val recorder = studio.recorder
        // All four were built when the job was accepted, with the key of that moment (the job is still waiting for its
        // writer's first answer).
        assertEquals(listOf(KEY_ONE), recorder.writers)
        assertEquals(
            listOf(KEY_ONE),
            recorder.locators,
            "the locator is built at acceptance, not inside the running job"
        )
        assertEquals(listOf(KEY_ONE), recorder.lookers, "so is the looker")
        assertEquals(listOf<String?>(KEY_ONE), recorder.generators)
        assertEquals(HttpStatusCode.OK, client.putJson("/api/settings/keys/gemini", key()).status)
        gate.complete(Unit)
        val job = app.awaitJob(first)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf(KEY_ONE), recorder.writers, "no writer was built after the key changed")
        assertEquals(listOf(KEY_ONE), recorder.locators, "no locator either")
        assertEquals(listOf(KEY_ONE), recorder.lookers, "nor a looker")
        assertEquals(listOf<String?>(KEY_ONE), recorder.generators)
        // "auto" would keep the design the first production made; "new" asks the model again.
        val second = app.awaitJob(
            client.startedProduction(GOLDEN, "{$DESIGN_FORMATS,\"provider\":\"gemini\",\"design\":\"new\"}")
        )
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(listOf(KEY_ONE, KEY_TWO), recorder.writers)
        assertEquals(listOf(KEY_ONE, KEY_TWO), recorder.locators)
        assertEquals(listOf(KEY_ONE, KEY_TWO), recorder.lookers)
        assertEquals(listOf<String?>(KEY_ONE, KEY_TWO), recorder.generators)
    }

    @Test
    fun `a hero generation whose generator waits keeps the key it was accepted with while a new key is saved, and the next one gets the new key`() = testApplication {
        val gate = CompletableDeferred<Unit>()
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(dir.resolve("settings/.env"), "GEMINI_API_KEY=$KEY_ONE\n"),
            renderer = true,
            generator = { name, _ -> FakeGenerator(id = name.flag, onCall = { gate.await() }) }
        )
        val app = studio.app
        seedIfNeeded(app)
        application { studioModule(app) }
        val request = "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"gemini\"}"
        val first = client.postJson("/api/campaigns/$GOLDEN/generations", request)
        assertEquals(HttpStatusCode.Accepted, first.status, first.bodyAsText())
        assertEquals(listOf<String?>(KEY_ONE), studio.recorder.generators)
        assertEquals(HttpStatusCode.OK, client.putJson("/api/settings/keys/gemini", key()).status)
        gate.complete(Unit)
        val job = app.awaitJob(first.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf<String?>(KEY_ONE), studio.recorder.generators, "the running job built nothing again")
        val next = client.postJson("/api/campaigns/$GOLDEN/generations", request)
        assertEquals(HttpStatusCode.Accepted, next.status, next.bodyAsText())
        app.awaitJob(next.bodyAsText().obj().str("jobId"))
        assertEquals(listOf<String?>(KEY_ONE, KEY_TWO), studio.recorder.generators)
    }

    @Test
    fun `a key removed after its check is a 409 provider_unavailable from every build, never another exception`() = testApplication {
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(
                dir.resolve("settings/.env"),
                "GEMINI_API_KEY=$KEY_ONE\nOPENAI_API_KEY=$KEY_TWO\n"
            )
        )
        val app = studio.app
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/keys/gemini").status)
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/keys/openai").status)
        val note = "Not available: add a Gemini key in Settings."
        val builds = listOf<() -> Unit>(
            { app.providerService.generatorFor(GeneratorName.GEMINI) },
            { app.providerService.layoutWriterFor() },
            { app.providerService.translatorFor() }
        )
        for (build in builds) {
            val refusal = assertFailsWith<ApiException> { build() }
            assertEquals(HttpStatusCode.Conflict, refusal.status)
            assertEquals("provider_unavailable", refusal.code)
            assertEquals(note, refusal.message)
        }
        assertEquals(
            "Not available: add an OpenAI key in Settings.",
            assertFailsWith<ApiException> { app.providerService.generatorFor(GeneratorName.OPENAI) }.message
        )
        assertNull(app.providerService.subjectLocatorFor())
        assertNull(app.providerService.designLookerFor())
        assertEquals(emptyList(), studio.recorder.all(), "nothing was built")
        // The window between the check and the read: the build's own read of a map that no longer has the key.
        val gone = assertFailsWith<ApiException> { app.providerService.keyIn(emptyMap(), ProviderKey.GEMINI) }
        assertEquals("provider_unavailable", gone.code)
        assertEquals(note, gone.message)
    }

    @Test
    fun `while a key is saved and removed again and again, every build is a build or a 409 provider_unavailable, and nothing else is thrown`() {
        val studio = keyedStudio(dir)
        val app = studio.app
        runBlocking {
            val changing = launch(Dispatchers.Default) {
                repeat(40) {
                    studio.store.save(ProviderKey.GEMINI, if (it % 2 == 0) KEY_ONE else KEY_TWO)
                    studio.store.remove(ProviderKey.GEMINI)
                }
            }
            val building = List(3) {
                launch(Dispatchers.Default) {
                    repeat(1500) {
                        val builds = listOf<() -> Unit>(
                            { app.providerService.layoutWriterFor() },
                            { app.providerService.generatorFor(null) },
                            { app.providerService.translatorFor() },
                            { app.providerService.subjectLocatorFor() },
                            { app.providerService.designLookerFor() }
                        )
                        for (build in builds) {
                            try {
                                build()
                            } catch (e: ApiException) {
                                assertEquals("provider_unavailable", e.code)
                            }
                        }
                    }
                }
            }
            joinAll(changing, *building.toTypedArray())
        }
        assertTrue(studio.recorder.all().all { it == KEY_ONE || it == KEY_TWO }, "every build was given a whole key")
        assertEquals(setOf(KEY_ONE, KEY_TWO), app.providerService.secretValues().toSet())
    }
}
