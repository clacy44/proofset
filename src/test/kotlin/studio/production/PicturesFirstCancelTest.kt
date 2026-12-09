package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.conceptAnswers
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** Waits (at most [seconds]) until [condition] holds, and fails with [what] when it does not. */
private suspend fun waitUntil(what: String, seconds: Long = 60, condition: () -> Boolean) {
    try {
        withTimeout(seconds.seconds) { while (!condition()) delay(10.milliseconds) }
    } catch (_: TimeoutCancellationException) {
        throw AssertionError("nothing happened in $seconds s: $what")
    }
}

/**
 * What a production sends and does when the model does not design it, what a cancel leaves of the pictures it made, and
 * what the layouts route does about a picture that an earlier production generated. Every provider is a recorded one.
 */
@Tag("slow")
class PicturesFirstCancelTest {
    @TempDir
    lateinit var dir: Path

    private val stages = listOf(
        "localize",
        "legalCheck",
        "resolveHeroes",
        "composeAndCheck",
        "report",
        "import",
        "review"
    )

    @Test
    fun `a production that keeps its design, a standard one and one with no key send what they always sent, in the order they always had`() {
        val locate = ScriptedGemini { _, _, _ -> error("a production that asks no design asks no locator") }
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val kept = produced(
            dir,
            conceptAnswers(),
            generator,
            removed = listOf(PACK_SHOT_PRODUCT),
            body = KEEPING_BODY,
            locate = locate,
            folder = "keep"
        )
        val standard = produced(
            dir,
            conceptAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            ai = false,
            removed = listOf(PACK_SHOT_PRODUCT),
            locate = locate,
            folder = "standard",
            body = "{\"provider\":\"placeholder\",\"formatIds\":[\"social-portrait\"]}"
        )
        val noKey = produced(
            dir,
            conceptAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            ai = false,
            keys = false,
            locate = locate,
            folder = "nokey",
            body = "{\"provider\":\"placeholder\",\"formatIds\":[\"social-portrait\"]}"
        )

        for ((name, run) in listOf("keep" to kept, "standard" to standard, "no key" to noKey)) {
            assertEquals(JobStatus.SUCCEEDED, run.job.status, "$name: ${run.job.error}")
            assertEquals(
                stages.flatMap { listOf("stageStarted" to it, "stageFinished" to it) },
                run.job.stageSequence(),
                name
            )
            assertTrue(run.job.events.none { it.stage in setOf("design", "ask", "prove") }, name)
            assertEquals(0, run.scripted.calls.get(), name)
            assertEquals(0, run.built.get(), "$name: no writer is built")
        }

        assertEquals(0, locate.calls.get(), "no locator is asked")
        assertEquals(1, generator.calls.get())
        assertEquals(
            kept.job.events("heroStarted").single { it.field("productId") == PACK_SHOT_PRODUCT }.field("prompt"),
            generator.prompts.single(),
            "the one call carries the prompt the hero stage told"
        )
    }

    @Test
    fun `a production cancelled while the model designs keeps the picture it generated and adopts nothing, and the next production reuses the picture`() = testApplication {
        val gate = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ -> gate.await(); liveBatchReply(candidateOf(input)) }
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val app = picturesApp(dir, scripted, generator)
        app.asAi(GOLDEN)
        app.withoutPhotographs(GOLDEN, PACK_SHOT_PRODUCT)
        application { studioModule(app) }
        val before = app.campaigns.require(GOLDEN)
        val jobId = client.startedProduction(GOLDEN, GENERATING_BODY)
        waitUntil("the model was asked") { scripted.calls.get() >= 1 }
        assertEquals(HttpStatusCode.OK, client.postJson("/api/jobs/$jobId/cancel", "").status)
        val job = app.awaitJob(jobId)
        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals(1, generator.calls.get(), "the picture was paid for before the design was asked for")
        val kept = app.assets
            .all()
            .filter { it.provenance.pipelineKey?.startsWith("$PACK_SHOT_PRODUCT/generated-1x1-") == true }
            .single()
        assertEquals(AssetStatus.ACTIVE, kept.status)
        assertEquals(before, app.campaigns.require(GOLDEN), "the campaign was not changed")
        assertTrue(job.events.none { it.type == "creativeDone" || (it.type == "stageStarted" && it.stage == "composeAndCheck") })
        assertEquals(emptyList(), app.documents.keys(GOLDEN), "no creative was imported")
        waitUntil("the production is no longer designing") { !app.designRegistry.isDesigning(GOLDEN) }

        val asked = scripted.calls.get()
        gate.complete(Unit)
        val second = app.awaitJob(client.startedProduction(GOLDEN, GENERATING_BODY))
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(1, generator.calls.get(), "the next production generates nothing")
        assertEquals(
            "generatedEarlier",
            second.events("heroResolved").first { it.field("productId") == PACK_SHOT_PRODUCT }.field("source")
        )
        assertEquals(
            withContext(Dispatchers.IO) { Files.readString(Path.of("src/test/resources/layout-prompts/pictures-golden.txt")) },
            picturesSection(scripted.inputs[asked])
        )
    }

    @Test
    fun `a production cancelled while a picture is generated has not asked the model, adopted nothing and kept no picture`() = testApplication {
        val gate = CompletableDeferred<Unit>()
        val scripted = conceptAnswers()
        val generator = recordedGenerator(PACK_SHOT_FILE, onCall = { gate.await() })
        val app = picturesApp(dir, scripted, generator)
        app.asAi(GOLDEN)
        app.withoutPhotographs(GOLDEN, PACK_SHOT_PRODUCT)
        application { studioModule(app) }
        val before = app.campaigns.require(GOLDEN)
        val jobId = client.startedProduction(GOLDEN, GENERATING_BODY)
        waitUntil("the picture was asked for") { generator.calls.get() >= 1 }
        assertEquals(HttpStatusCode.OK, client.postJson("/api/jobs/$jobId/cancel", "").status)
        val job = app.awaitJob(jobId)
        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals(0, scripted.calls.get(), "the model was not asked for a design before the picture existed")
        assertTrue(job.events.none { it.stage in setOf("design", "ask", "prove") })
        assertTrue(
            app.assets.all().none { it.provenance.pipelineKey?.startsWith("$PACK_SHOT_PRODUCT/generated-") == true }
        )
        assertEquals(before, app.campaigns.require(GOLDEN))
        waitUntil("the production is no longer designing") { !app.designRegistry.isDesigning(GOLDEN) }
        assertFalse(app.designRegistry.isDesigning(GOLDEN))
    }

    @Test
    fun `the layouts route generates nothing and does not look at a picture an earlier production generated`() = testApplication {
        val scripted = conceptAnswers()
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val asked = CopyOnWriteArrayList<GeneratorName?>()
        val app = picturesApp(dir, scripted, generator, asked = asked)
        app.withoutPhotographs(GOLDEN, PACK_SHOT_PRODUCT)
        application { studioModule(app) }
        // A production that asks no design generates the picture and chooses it; the person then takes the choice away
        // again, so the product has none chosen.
        val production = app.awaitJob(client.startedProduction(GOLDEN, GENERATING_BODY))
        assertEquals(JobStatus.SUCCEEDED, production.status, production.error)
        assertEquals(1, generator.calls.get())
        app.withoutPhotographs(GOLDEN, PACK_SHOT_PRODUCT)
        val providersBefore = asked.size
        val layouts = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, layouts.status, layouts.error)
        assertTrue(NO_PHOTOGRAPH_YET in scripted.inputs.first())
        assertEquals(providersBefore, asked.size, "no picture provider was asked for")
        assertEquals(1, generator.calls.get())
    }
}
