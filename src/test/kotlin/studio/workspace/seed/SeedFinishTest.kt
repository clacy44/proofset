package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.testApp
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The step after the first start that gives the example campaigns their made designs and their creatives. */
@Tag("slow")
class SeedFinishTest {
    @TempDir
    lateinit var dir: Path

    private val later = listOf("turn-it-up" to "scorchline", "own-the-climb" to "strideon", "skin-simplified" to "veil-lab")

    /** Runs the step and waits until no job of the campaigns is running any more. */
    private fun finish(app: StudioApp) = runBlocking {
        finishExamples(app)
        settled(app)
    }

    private suspend fun settled(app: StudioApp) = withTimeout(10.minutes) {
        while (later.any { app.jobRunner.active(it.first).isNotEmpty() })
            delay(200)
    }

    private fun produceJobs(app: StudioApp, campaignId: String): List<Job> =
        app.jobs.forCampaign(campaignId).filter { it.kind == JobKind.PRODUCE }

    private fun assertOnItsMadeDesign(app: StudioApp, campaignId: String, brandId: String) {
        val layout = readExampleLayout(exampleLayoutFile(Path.of("examples/$brandId")))
        val campaign = app.campaigns.require(campaignId)
        assertEquals(layout.id, campaign.templateId, campaignId)
        assertEquals(DesignMode.AI, campaign.designMode, campaignId)
        assertEquals(layout.direction, campaign.designDirection, campaignId)
        assertEquals(1L, campaign.revision, campaignId)
        val found = assertIs<LayoutLookup.Found>(app.layouts.lookup(layout.id), campaignId)
        assertEquals("accepted", found.layout.status.name.lowercase(), campaignId)
        assertEquals(campaignId, found.layout.provenance.campaignId, campaignId)
        assertTrue(found.layout.proof.sizes > 0, "$campaignId: the proof was made on this machine")
    }

    private fun assertProduced(app: StudioApp, campaignId: String) {
        val job = produceJobs(app, campaignId).single()
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("keep", job.request.getValue("design").jsonPrimitive.content, campaignId)
        assertEquals("placeholder", job.request.getValue("provider").jsonPrimitive.content, campaignId)
        assertTrue(job.events.any { it.message == "Seed production: no images generated." }, campaignId)
        assertTrue(job.events.none { it.type == "providerCall" || it.type == "candidateSaved" }, campaignId)
        val campaign = app.campaigns.require(campaignId)
        assertEquals(app.campaignViews.expectedKeys(campaign).size, app.campaignViews.view(campaign).counts.documents, campaignId)
        assertTrue(app.documents.failures(campaignId).isEmpty(), "$campaignId: no creative fails its layout")
    }

    private fun assertOnStandardDesign(app: StudioApp, campaignId: String) {
        val campaign = app.campaigns.require(campaignId)
        assertEquals("diagonal", campaign.templateId, campaignId)
        assertEquals(DesignMode.STANDARD, campaign.designMode, campaignId)
        assertEquals(0L, campaign.revision, campaignId)
    }

    @Test
    fun `the first start leaves the new examples on their standard design with their pictures, no creatives and no job`() {
        val app = seededApp(dir)

        for ((campaignId, _) in later) {
            assertOnStandardDesign(app, campaignId)
            assertTrue(app.documents.keys(campaignId).isEmpty(), campaignId)
            assertTrue(app.jobs.forCampaign(campaignId).isEmpty(), campaignId)
            val media = app.campaigns.require(campaignId).media.values
            assertTrue(media.all { it.productAssetId != null && it.backdropAssetId != null }, campaignId)
        }

        assertTrue(app.layouts.ids().isEmpty(), "no design is stored before the step has run")
        assertEquals(setOf("turn-it-up", "own-the-climb", "skin-simplified"), assertNotNull(readExampleProgress(app.workspace)).campaigns.keys)
    }

    @Test
    fun `the step gives each new example its made design, proved on this machine, and starts an ordinary job that keeps it`() {
        val app = seededApp(dir)
        finish(app)

        for ((campaignId, brandId) in later) {
            assertOnItsMadeDesign(app, campaignId, brandId)
            assertProduced(app, campaignId)
        }

        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("turn-it-up"))
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("own-the-climb"))
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("skin-simplified"))
    }

    @Test
    fun `a design that does not pass leaves the campaign on its standard design, and its creatives are still made`() {
        val examples = copiedExamples()
        val file = exampleLayoutFile(examples.resolve("scorchline"))
        val broken = Json.parseToJsonElement(Files.readString(file)).jsonObject.toMutableMap()
        broken["plan"] = JsonObject(emptyMap())
        Files.writeString(file, JsonObject(broken).toString())
        val app = testApp(dir, examples = examples)
        runBlocking { seedIfNeeded(app) }
        finish(app)

        assertOnStandardDesign(app, "turn-it-up")
        assertTrue(app.layouts.ids().none { it == "made-turnitup" })
        assertProduced(app, "turn-it-up")
        assertOnItsMadeDesign(app, "own-the-climb", "strideon")
        assertProduced(app, "own-the-climb")
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("turn-it-up"))
    }

    @Test
    fun `a start after an interruption finishes a campaign whose job was not started, and starts no job twice`() {
        val first = seededApp(dir)
        val example = readExampleLayout(exampleLayoutFile(Path.of("examples/scorchline")))
        assertEquals(1L, runBlocking { designExample(first, first.campaigns.require("turn-it-up"), example) })
        assertOnItsMadeDesign(first, "turn-it-up", "scorchline")
        assertTrue(produceJobs(first, "turn-it-up").isEmpty(), "the process ended before the job was started")

        val second = testApp(dir)
        finish(second)

        for ((campaignId, brandId) in later) {
            assertOnItsMadeDesign(second, campaignId, brandId)
            assertProduced(second, campaignId)
        }

        val third = testApp(dir)
        finish(third)

        for ((campaignId, _) in later)
            assertEquals(1, produceJobs(third, campaignId).size, "$campaignId: a finished campaign is not started again")
    }

    @Test
    fun `a job that was started and then lost is not started again`() {
        val app = seededApp(dir)
        finish(app)
        val jobId = produceJobs(app, "turn-it-up").single().id
        Files.delete(app.workspace.jobFile(jobId))

        finish(testApp(dir))

        assertTrue(produceJobs(testApp(dir), "turn-it-up").isEmpty(), "the person presses Create creatives")
    }

    @Test
    fun `an older workspace, which has no record of examples left to finish, is left alone`() {
        val app = seededApp(dir)
        Files.delete(exampleProgressFile(app.workspace))
        finish(app)

        for ((campaignId, _) in later) {
            assertOnStandardDesign(app, campaignId)
            assertTrue(app.jobs.forCampaign(campaignId).isEmpty(), campaignId)
        }

        assertTrue(app.layouts.ids().isEmpty())
    }

    @Test
    fun `a campaign a person has changed since the first start is left as it is`() {
        val app = seededApp(dir)
        val changed = app.campaigns.require("turn-it-up")
        app.campaigns.write(changed.copy(name = "Turn It Up, my copy", revision = changed.revision + 1))
        finish(app)

        val campaign = app.campaigns.require("turn-it-up")
        assertEquals("diagonal", campaign.templateId)
        assertEquals(DesignMode.STANDARD, campaign.designMode)
        assertTrue(app.jobs.forCampaign("turn-it-up").isEmpty())
        assertOnItsMadeDesign(app, "own-the-climb", "strideon")
    }

    @Test
    fun `a campaign a person saves while its design is made gets neither the design nor a job`() {
        val app = seededApp(dir)
        val lock = app.workspace.campaignLock("turn-it-up")

        runBlocking {
            lock.lock()

            val step = launch(Dispatchers.Default) { finishExamples(app) }

            withTimeout(2.minutes) {
                while ("made-turnitup" !in app.layouts.ids())
                    delay(50)
            }

            val changed = app.campaigns.require("turn-it-up")
            app.campaigns.write(changed.copy(name = "Turn It Up, my copy", revision = changed.revision + 1))
            lock.unlock()
            step.join()
            settled(app)
        }

        val campaign = app.campaigns.require("turn-it-up")
        assertEquals("Turn It Up, my copy", campaign.name)
        assertEquals("diagonal", campaign.templateId)
        assertEquals(DesignMode.STANDARD, campaign.designMode)
        assertEquals(1L, campaign.revision)
        assertTrue(produceJobs(app, "turn-it-up").isEmpty(), "no job is started on a campaign a person saved")
        assertOnItsMadeDesign(app, "own-the-climb", "strideon")
        assertProduced(app, "own-the-climb")
    }

    @Test
    fun `a campaign a person changes after its design was given is not started when the step is resumed`() {
        val first = seededApp(dir)
        val example = readExampleLayout(exampleLayoutFile(Path.of("examples/scorchline")))
        runBlocking { designExample(first, first.campaigns.require("turn-it-up"), example) }
        val pointed = first.campaigns.require("turn-it-up")
        first.campaigns.write(pointed.copy(name = "Turn It Up, my copy", revision = pointed.revision + 1))

        val second = testApp(dir)
        finish(second)

        val campaign = second.campaigns.require("turn-it-up")
        assertEquals("Turn It Up, my copy", campaign.name)
        assertEquals(example.id, campaign.templateId)
        assertEquals(2L, campaign.revision)
        assertTrue(produceJobs(second, "turn-it-up").isEmpty(), "no job is started on a campaign a person changed")
        assertOnItsMadeDesign(second, "own-the-climb", "strideon")
        assertProduced(second, "own-the-climb")
    }

    @Test
    fun `no job is started for a campaign whose revision is not the one the step left`() {
        val app = seededApp(dir)
        val saved = app.campaigns.require("turn-it-up")
        app.campaigns.write(saved.copy(name = "Turn It Up, my copy", revision = saved.revision + 1))

        assertTrue(runBlocking { startCreatives(app, "turn-it-up", saved.revision) }, "the step is done with a campaign a person saved")
        assertTrue(app.jobs.forCampaign("turn-it-up").isEmpty())
    }

    @Test
    fun `a design that cannot be stored leaves the campaign on its standard design with its creatives, and is not tried again`() {
        val app = seededApp(dir)
        Files.writeString(app.workspace.resolve("layouts"), "a file where the folder of the designs belongs")
        finish(app)

        assertOnStandardDesign(app, "turn-it-up")
        assertProduced(app, "turn-it-up")
        assertOnStandardDesign(app, "own-the-climb")
        assertProduced(app, "own-the-climb")
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("turn-it-up"))
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("own-the-climb"))

        Files.delete(app.workspace.resolve("layouts"))
        val later = testApp(dir)
        finish(later)

        assertOnStandardDesign(later, "turn-it-up")
        assertTrue(later.layouts.ids().isEmpty(), "the design is not tried again at a later start")
        assertEquals(1, produceJobs(later, "turn-it-up").size)
    }

    @Test
    fun `a design that was refused is not tried again when the job start is refused, and the job is tried at the next start`() {
        val examples = copiedExamples()
        val file = exampleLayoutFile(examples.resolve("scorchline"))
        val good = Files.readString(file)
        val broken = Json.parseToJsonElement(good).jsonObject.toMutableMap()
        broken["plan"] = JsonObject(emptyMap())
        Files.writeString(file, JsonObject(broken).toString())
        val app = testApp(dir, examples = examples)
        runBlocking { seedIfNeeded(app) }
        val whole = app.campaigns.require("turn-it-up")
        app.campaigns.write(whole.copy(brief = whole.brief.copy(message = "")))
        finish(app)

        assertEquals(ExampleState.DESIGNED, readExampleProgress(app.workspace)?.campaigns?.getValue("turn-it-up"))
        assertEquals(ExampleState.STARTED, readExampleProgress(app.workspace)?.campaigns?.getValue("own-the-climb"))
        assertTrue(produceJobs(app, "turn-it-up").isEmpty(), "the refused job was not started")
        assertOnStandardDesign(app, "turn-it-up")

        app.campaigns.write(whole)
        Files.writeString(file, good)
        val next = testApp(dir, examples = examples)
        finish(next)

        assertOnStandardDesign(next, "turn-it-up")
        assertTrue(next.layouts.ids().none { it == "made-turnitup" }, "the design was not tried a second time")
        assertProduced(next, "turn-it-up")
        assertEquals(ExampleState.STARTED, readExampleProgress(next.workspace)?.campaigns?.getValue("turn-it-up"))
    }

    @Test
    fun `a design that was saved is kept when the job start is refused, and the job is tried at the next start`() {
        val app = seededApp(dir)
        val whole = app.campaigns.require("turn-it-up")
        app.campaigns.write(whole.copy(formatIds = emptyList()))
        finish(app)

        assertEquals(ExampleState.DESIGNED, readExampleProgress(app.workspace)?.campaigns?.getValue("turn-it-up"))
        assertOnItsMadeDesign(app, "turn-it-up", "scorchline")
        assertTrue(produceJobs(app, "turn-it-up").isEmpty(), "the refused job was not started")
        val stored = Files.readString(app.workspace.resolve("layouts", "made-turnitup.json"))

        app.campaigns.write(app.campaigns.require("turn-it-up").copy(formatIds = whole.formatIds))
        val next = testApp(dir)
        finish(next)

        assertOnItsMadeDesign(next, "turn-it-up", "scorchline")
        assertProduced(next, "turn-it-up")
        val kept = Files.readString(next.workspace.resolve("layouts", "made-turnitup.json"))
        assertEquals(stored, kept, "the design was not saved a second time")
        assertEquals(ExampleState.STARTED, readExampleProgress(next.workspace)?.campaigns?.getValue("turn-it-up"))
    }

    /** A copy of the examples folder inside the test's own folder. */
    private fun copiedExamples(): Path {
        val examples = dir.resolve("examples")
        Files.walk(Path.of("examples")).use { paths ->
            paths.forEach { source ->
                val target = examples.resolve(Path.of("examples").relativize(source).toString())

                if (Files.isDirectory(source))
                    Files.createDirectories(target)
                else
                    Files.copy(source, target)
            }
        }
        return examples
    }
}
