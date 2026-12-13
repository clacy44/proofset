package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.design.layout.plainPath
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The design stage of a production when something it does not know goes wrong inside it (a state that should not be, a
 * file that cannot be read): the production is built with the standard design, as after any other fallback, and tells
 * nothing of the exception. A cancellation and a job's own failure still end the job. The writer of designs is a
 * stand-in whose parts throw; no provider is ever called.
 */
@Tag("slow")
class DesignStageUnexpectedFailureTest {
    @TempDir
    lateinit var dir: Path

    /**
     * What the exceptions below say: a path of the machine and a line of a brief, neither of which may be shown to a
     * person.
     */
    private val leaked = "C:/Users/someone/studio/workspace/layouts/made-abcd1234.json says: Spring launch, buy two get one free"

    /** A writer of designs that stops, with [failure], as soon as the stage names it in the first event. */
    private fun brokenWriter(failure: () -> Throwable) = object : LayoutWriter {
        override val id: String get() = throw failure()
        override val model: String get() = "broken-model"
        override suspend fun write(
            system: String,
            prompt: String,
            pictures: List<PromptPicture>,
            thinking: String?,
            schema: AnswerSchema
        ): LayoutReply = error("no call is made")
    }

    private fun appWith(writer: LayoutWriter, built: AtomicInteger = AtomicInteger()): StudioApp {
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
            plainPath + mapOf("GEMINI_API_KEY" to FAKE_KEY),
            // recorded before systems (prompt 12 and earlier)
            designSystems = emptyList(),
            generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("only the placeholder picture provider is built here") },
            layoutWriterFactory = { _, _, _ -> built.incrementAndGet(); writer }
        )
        runBlocking { seedIfNeeded(app) }
        app.asAi(GOLDEN)
        return app
    }

    private fun templatesOfCreatives(app: StudioApp): Map<DocKey, String> =
        app.documents.keys(GOLDEN).associateWith { app.documents.read(GOLDEN, it)!!.origin!!.templateId }

    @Test
    fun `an exception the stage does not know ends in the fallback with the calls-failed reason, builds the creatives and shows nothing of the exception`() = testApplication {
        val built = AtomicInteger()
        val app = appWith(brokenWriter { IllegalStateException(leaked) }, built)
        application { studioModule(app) }
        val standard = app.campaigns.require(GOLDEN).templateId
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, built.get(), "the stage was asked for, so a writer was built")
        val block = job.designBlock()
        assertEquals("fallback", block.str("outcome"))
        assertEquals("callsFailed", block.str("reason"))
        assertEquals(standard, block.str("templateId"))
        val sentence =
            "The model could not be asked: The design stage stopped because of a problem on the server. " +
                "The details are in the server log. " +
                "The creatives use the standard design ${builtInTemplate(standard)!!.name}."
        assertEquals(sentence, block.str("message"))
        assertTrue((job.result!!.getValue("built").jsonPrimitive.content.toInt()) > 0, "the creatives were built")
        assertEquals(setOf(standard), templatesOfCreatives(app).values.toSet())
        val shown = job.events.joinToString("\n") { it.message + " " + it.data } + job.result + job.error + job.request
        assertFalse(shown.contains("someone"), shown)
        assertFalse(shown.contains("Spring launch"), shown)
        assertFalse(shown.contains("IllegalStateException"), shown)
        assertEquals(emptyList(), app.layouts.ids(), "no design was made")
    }

    @Test
    fun `a file of the design library that cannot be read ends in the same fallback`() = testApplication {
        val app = appWith(brokenWriter { IOException(leaked) })
        application { studioModule(app) }
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("callsFailed", job.designBlock().str("reason"))
        assertFalse(job.events.joinToString("\n") { it.message + " " + it.data }.contains("someone"))
    }

    @Test
    fun `a cancellation inside the stage is not swallowed, the job is cancelled and no design is reported`() = testApplication {
        val app = appWith(brokenWriter { CancellationException(leaked) })
        application { studioModule(app) }
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals(emptyList(), job.events.filter { it.type == "stageFinished" && it.stage == "design" })
        assertEquals(emptyList(), app.documents.keys(GOLDEN))
    }

    @Test
    fun `a failure that is the job's own still stops the production with its own sentence`() = testApplication {
        val app = appWith(brokenWriter { JobFailure("The design could not be used.") })
        application { studioModule(app) }
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("The design could not be used.", job.error)
        assertEquals(emptyList(), app.documents.keys(GOLDEN))
    }
}
