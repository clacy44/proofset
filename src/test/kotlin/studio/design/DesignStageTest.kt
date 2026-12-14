package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.conceptOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.locateNotFound
import io.github.clacy44.creative.studio.design.layout.madeLayoutFile
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedAnswer
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.layout.storeUsedDesigns
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.picturesApp
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.with
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The design stage of a production: a campaign the model designs gets a design (or a standard one, with the reason)
 * before anything is built, and a campaign that uses a standard design is produced exactly as before. Every answer is a
 * recorded one; the studio builds the placeholder picture provider and a counted writer only.
 */
@Tag("slow")
class DesignStageTest {
    @TempDir
    lateinit var dir: Path

    private val archName = builtInTemplate("arch")!!.name

    private fun layoutOf(app: StudioApp, id: String) = (app.layouts.lookup(id) as LayoutLookup.Found).layout

    private fun templatesOfCreatives(app: StudioApp, campaignId: String = GOLDEN): Map<DocKey, String> =
        app.documents.keys(campaignId).associateWith { app.documents.read(campaignId, it)!!.origin!!.templateId }

    private fun jobFiles(app: StudioApp): List<Path> {
        val folder = app.workspace.root.resolve("jobs")
        return if (Files.isDirectory(folder)) Files.list(folder).use { it.toList() } else emptyList()
    }

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(120.seconds) {
        while (!condition())
            delay(25.milliseconds)
    }

    /** The design a layoutSaved event tells, with the counts of its stored proof. */
    private fun savedDesignOf(app: StudioApp, event: JobEvent): SavedDesign {
        val data = event.data!!
        val layout = layoutOf(app, data.str("layoutId"))

        return SavedDesign(
            layoutId = layout.id,
            index = event.number("index"),
            name = layout.name,
            dropped = layout.proof.dropped,
            squeezed = layout.proof.squeezed,
            campaignDropped = event.number("campaignDropped"),
            campaignSqueezed = event.number("campaignSqueezed"),
            richness = data.getValue("richness").jsonPrimitive.double,
            standard = data.getValue("standard").jsonPrimitive.double,
            gain = data.getValue("gain").jsonPrimitive.double,
            measured = data.getValue("richnessMeasured").jsonPrimitive.boolean,
            alikeEarlier = data.getValue("alikeEarlier").jsonPrimitive.boolean
        )
    }

    private fun decimals(value: Double) = String.format(Locale.ROOT, "%.2f", value)

    // A campaign that uses a standard design is produced as it always was.

    @Test
    fun `a campaign that uses a standard design is produced with no writer built, no call, no design event and the result it always had`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }
        assertEquals(DesignMode.STANDARD, app.campaigns.require(GOLDEN).designMode)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get(), "no writer is built for a standard campaign")
        assertEquals(emptyList(), job.events.filter { it.stage in setOf("design", "ask", "prove") || it.type == "providerCall" || it.type == "layoutSaved" }.map { it.type to it.stage })
        assertEquals(setOf("runId", "built", "failed", "blocked"), job.result!!.keys)
        assertEquals(buildJsonObject { put("formatIds", JsonArray(listOf(JsonPrimitive("social-square"), JsonPrimitive("leaderboard")))); put("provider", "placeholder") }, job.request, "the job keeps the request as it was sent")
        assertEquals(emptyList(), app.layouts.ids())
        assertEquals(setOf("arch"), templatesOfCreatives(app).values.toSet())
    }

    @Test
    fun `a standard campaign asked to keep its design, and one asked for the default, build no writer either, and a key and a picture provider change nothing`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }

        for (design in listOf("keep", "auto")) {
            val job = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody("\"design\":\"$design\"")))
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            assertEquals(setOf("runId", "built", "failed", "blocked"), job.result!!.keys, design)
            assertEquals(emptyList(), job.designEvents(), design)
        }

        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get())
    }

    @Test
    fun `a new design for a campaign that uses a standard design is a conflict with no job, and a design value that is not allowed is a bad request`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }
        val refused = assertError(client.startProduction(GOLDEN, placeholderBody("\"design\":\"new\"")), HttpStatusCode.Conflict, "standard_design")
        assertEquals("This campaign uses a standard design, so the model does not design it. Switch it to the model's design first.", refused.str("message"))
        val bad = assertError(client.startProduction(GOLDEN, placeholderBody("\"design\":\"fresh\"")), HttpStatusCode.BadRequest, "bad_request")
        assertEquals("The \"design\" must be auto, new or keep, but is \"fresh\".", bad.str("message"))
        assertEquals(emptyList(), jobFiles(app), "no job was queued")
        assertEquals(0, built.get())
        app.asAi(GOLDEN)
        assertError(
            client.startProduction(GOLDEN, placeholderBody("\"design\":\"Keep\"")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(emptyList(), jobFiles(app))
        assertEquals(0, built.get(), "a request that is refused builds no writer")
    }

    // A campaign the model designs.

    @Test
    fun `three designs are asked for, the one that leaves out and squeezes the least is adopted, and the creatives are built in it`() = testApplication {
        // Each candidate is answered with the recorded plan of the family it is asked for (arch, diagonal, orbit). The
        // diagonal is the one with the wide text areas, so that the adopted design is the second candidate and not the
        // first by the order: they prove on this campaign with 93 (arch), 91 (diagonal) and 99 (orbit) left out.
        val scripted = ScriptedGemini { _, input, _ -> if (conceptOf(input) == "diagonal") okRecorded("good-diagonal-wide-text-golden") else goodAnswerFor(input) }
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val before = app.campaigns.require(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get())
        assertEquals(1, built.get())

        val saved = job.events("layoutSaved").map { it.data!!.str("layoutId") to it.number("index") }
        assertEquals(3, saved.size)
        val designs = job.events("layoutSaved").map { savedDesignOf(app, it) }
        // The diagonal, the second candidate: its gain is in the same step as the first candidate's, as many of the campaign's
        // words are left out in both, and it squeezes fewer.
        val expectedDesign = designs.single { it.index == 2 }
        val expected = expectedDesign.layoutId to expectedDesign.index
        assertEquals(listOf(2, 1, 3), chooseDesign(designs).map { it.index }, "the order of the designs that passed")

        for (design in designs) {
            assertTrue(design.standard > 0.0 && design.richness > 0.0, "the design was scored: ${design.layoutId} ${design.richness}")
            assertEquals(design.gain, Math.round((design.richness - design.standard) * 1000) / 1000.0, 1e-9, "the gain is the richness less the standard")
        }

        val campaign = app.campaigns.require(GOLDEN)
        assertEquals(expected.first, campaign.templateId, "the diagonal design, the second candidate, is adopted")
        assertTrue(campaign.revision > before.revision, "the adoption is a save of the campaign")
        assertEquals(LayoutStatus.ACCEPTED, layoutOf(app, expected.first).status)
        assertNotNull(layoutOf(app, expected.first).decidedAt)
        assertEquals(
            setOf(LayoutStatus.CANDIDATE),
            saved.filter { it.first != expected.first }.map { layoutOf(app, it.first).status }.toSet(),
            "the others stay candidates"
        )
        assertEquals(
            setOf(expected.first),
            templatesOfCreatives(app).values.toSet(),
            "every creative is built in the adopted design"
        )

        val design = job.designBlock()
        assertEquals("made", design.str("outcome"))
        assertEquals(expected.first, design.str("templateId"))
        assertEquals("model", design.str("source"))
        assertEquals(expected.second, design.getValue("index").jsonPrimitive.content.toInt())
        assertEquals(
            saved.sortedBy { it.second }.map { it.first },
            design.getValue("candidates").jsonArray.map { it.jsonPrimitive.content }
        )
        assertFalse(design.containsKey("reason") || design.containsKey("message"))

        // The events: the pipeline's pictures, the stage with the writer's own inside it, then the pipeline's
        // creatives.
        val pictures = job.events.indexOfFirst { it.type == "stageFinished" && it.stage == "resolveHeroes" }
        val started = job.events.indexOfFirst { it.type == "stageStarted" && it.stage == "design" }
        val askStarted = job.events.indexOfFirst { it.type == "stageStarted" && it.stage == "ask" }
        val askFinished = job.events.indexOfFirst { it.type == "stageFinished" && it.stage == "ask" }
        val finished = job.events.indexOfFirst { it.type == "stageFinished" && it.stage == "design" }
        val compose = job.events.indexOfFirst { it.type == "stageStarted" && it.stage == "composeAndCheck" }
        assertTrue(pictures in 0 until started && started < askStarted && askStarted < askFinished && askFinished < finished && finished < compose, listOf(pictures, started, askStarted, askFinished, finished, compose).toString())
        assertEquals("Designing the creatives from the brief and the brand kit.", job.events[started].message)
        assertEquals("3", job.events[started].data!!.getValue("count").jsonPrimitive.content)
        assertEquals("gemini", job.events[started].data!!.str("provider"))
        assertTrue(
            Regex("Made 3 of 3 designs in [0-9]+ s[.]").matches(job.events[askFinished].message),
            job.events[askFinished].message
        )
        val end = job.events[finished]
        assertEquals(
            "The creatives use ${layoutOf(app, expected.first).name}, a design by Gemini of the 3 that passed (richness ${decimals(expectedDesign.richness)}, gain ${decimals(expectedDesign.gain)} over the standard design of its kind). It leaves out the fewest of the campaign's words, and no other design is richer by a full step of the measure.",
            end.message
        )
        assertEquals(setOf("outcome", "templateId", "name", "index", "candidates", "provider", "model", "dropped", "squeezed", "richness", "gain"), end.data!!.keys)
        assertEquals(expectedDesign.richness, end.data.getValue("richness").jsonPrimitive.double, 1e-9)
        assertEquals(expectedDesign.gain, end.data.getValue("gain").jsonPrimitive.double, 1e-9)
        assertEquals(layoutOf(app, expected.first).proof.dropped, end.number("dropped"), "the stage tells what the stored proof of the adopted design says was left out")
        assertEquals(layoutOf(app, expected.first).proof.squeezed, end.number("squeezed"), "and what it says was squeezed")
        assertTrue(end.number("dropped") > 0, "the proof of the recorded answers does leave something out, so a swap of the two counts is seen")
        assertTrue(job.events.none { it.type == "warning" && it.stage == "design" })
        assertEquals(3, job.events("providerCall").size)
        assertTrue(
            job.events("providerCall").all { it.data!!.str("provider") == "gemini" },
            "the writer's calls are told as the generate job's are"
        )

        // The files carry the production's job: the answers by its id, the designs with it in their provenance.
        for (index in 1..3)
            assertTrue(
                Files.isRegularFile(app.workspace.root.resolve("layouts/answers/${job.id}-$index-1.json")),
                "answer $index"
            )

        saved.forEach { (id, _) ->
            assertEquals(job.id, layoutOf(app, id).provenance.jobId)
            assertEquals(GOLDEN, layoutOf(app, id).provenance.campaignId)
        }
    }

    @Test
    fun `a second production keeps the design the first one made, asks nothing and says it kept it`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val first = app.awaitJob(client.startedProduction(GOLDEN))
        val adopted = first.designBlock().str("templateId")
        val second = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(3, scripted.calls.get(), "no call was made for the second production")
        assertEquals(emptyList(), second.designEvents())
        assertEquals(emptyList(), second.events.filter { it.stage == "ask" })
        val design = second.designBlock()
        assertEquals("kept", design.str("outcome"))
        assertEquals(adopted, design.str("templateId"))
        assertEquals("model", design.str("source"))
        assertEquals(emptyList(), design.getValue("candidates").jsonArray)
        assertEquals(adopted, app.campaigns.require(GOLDEN).templateId)
    }

    @Test
    fun `a new design is asked for on request, the old one stays accepted, and the creatives that follow the campaign move to it while one with its own design keeps it`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val first = app.awaitJob(client.startedProduction(GOLDEN))
        val old = first.designBlock().str("templateId")
        val own = "hot-cake-mix/social-square/es-MX"
        assertEquals(
            HttpStatusCode.OK,
            client.postJson("/api/campaigns/$GOLDEN/documents/$own/rebuild", "{\"templateId\":\"orbit\"}").status
        )
        // The round is not this test's subject: with the finished jobs removed, the second request is asked the first
        // round's concepts again.
        app.jobs.removeFinished(GOLDEN)
        val second = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody("\"design\":\"new\"")))
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(6, scripted.calls.get())
        val block = second.designBlock()
        assertEquals("made", block.str("outcome"))
        val adopted = block.str("templateId")
        assertNotEquals(old, adopted)
        assertEquals(adopted, app.campaigns.require(GOLDEN).templateId)
        assertEquals(LayoutStatus.ACCEPTED, layoutOf(app, old).status, "the earlier design stays accepted")
        assertEquals(LayoutStatus.ACCEPTED, layoutOf(app, adopted).status)
        val templates = templatesOfCreatives(app)
        assertEquals(
            "orbit",
            templates.getValue(DocKey.parse(own)!!),
            "a creative that has a design of its own keeps it"
        )
        assertEquals(
            setOf(adopted),
            templates.filterKeys { it.toString() != own }.values.toSet(),
            "the others follow the campaign"
        )
    }

    @Test
    fun `a production asks for the concepts of its own round, the first of the campaign in round 0 and the second in round 1`() = testApplication {
        val app = designApp(dir, conceptAnswers())
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val tokens = app.layoutContexts.layoutContext(GOLDEN).proof.tokens
        fun asked(job: Job) = job.events("candidateStarted")
            .sortedBy { it.number("index") }
            .map { it.data!!.str("family") to it.data.str("concept") }
        fun expected(round: Int) = conceptsFor(3, PictureKind.PACK_SHOT, tokens, round).map { planTypeWord(it.family) to it.id }
        val first = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(expected(0), asked(first), "the first production asks for the concepts of round 0")
        // What the second production's answers come to is not this test's subject: the concepts it was asked for are.
        val second = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody("\"design\":\"new\"")))
        assertEquals(expected(1), asked(second), "the second production asks for the concepts of round 1")
        assertNotEquals(expected(0), expected(1))
    }

    @Test
    fun `a design that is kept builds with the campaign's own design, asks nothing and leaves no event, and the picture provider does not stop a design from being made`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val kept = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody("\"design\":\"keep\"")))
        assertEquals(JobStatus.SUCCEEDED, kept.status, kept.error)
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get(), "to keep builds no writer")
        assertEquals(emptyList(), kept.designEvents())
        assertEquals(emptyList(), app.layouts.ids())
        assertEquals(setOf("arch"), templatesOfCreatives(app).values.toSet())
        val block = kept.designBlock()
        assertEquals("kept", block.str("outcome"))
        assertEquals("arch", block.str("templateId"))
        assertEquals(archName, block.str("name"))
        assertEquals("standard", block.str("source"))
        // The same campaign, produced with the placeholder picture provider and no design field, is designed: the
        // provider has no part in it.
        val designed = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody()))
        assertEquals(3, scripted.calls.get())
        assertEquals("made", designed.designBlock().str("outcome"))
    }

    @Test
    fun `every call of the stage carries the campaign's direction on its own line, and the designs keep it`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN, "bright and loud")
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.inputs.size)
        scripted.inputs.forEach { assertTrue("\n\"bright and loud\"\n" in it, it) }
        job.events("layoutSaved").forEach { assertEquals("bright and loud", layoutOf(app, it.data!!.str("layoutId")).provenance.direction) }
    }

    @Test
    fun `a production of some of the products designs once, and the creatives of the others that follow the campaign move to the new design`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(client.startedProduction(GOLDEN)).status)
        assertEquals(setOf("arch"), templatesOfCreatives(app).values.toSet())
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN, placeholderBody("\"productIds\":[\"hot-cake-mix\"]")))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get())
        val adopted = job.designBlock().str("templateId")
        val templates = templatesOfCreatives(app)
        assertTrue(templates.keys.any { it.productId == "maple-style-syrup" }, "the other product has creatives")
        assertEquals(setOf(adopted), templates.values.toSet(), "the creatives outside the selection follow the campaign")
    }

    // When no design can be made, the production goes on with the campaign's own and says so.

    private fun fellBack(app: StudioApp, job: Job, reason: String, used: String = "arch"): JsonObject {
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val block = job.designBlock()
        assertEquals("fallback", block.str("outcome"))
        assertEquals(reason, block.str("reason"))
        assertEquals(used, block.str("templateId"))
        assertEquals(setOf(used), templatesOfCreatives(app).values.toSet(), "the creatives are built in $used")
        val warning = job.events("warning").single { it.stage == "design" && it.data!!.str("reason") != "unusable" }
        assertEquals(reason, warning.data!!.str("reason"))
        assertEquals(block.str("message"), warning.message)
        val finished = job.events.single { it.type == "stageFinished" && it.stage == "design" }
        assertEquals("fallback", finished.data!!.str("outcome"))
        assertTrue(job.events.indexOf(warning) < job.events.indexOf(finished))
        return block
    }

    @Test
    fun `without a Gemini key no writer is built and the creatives use the campaign's standard design`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, key = null, built = built)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "unavailable")
        assertEquals("The model did not design these creatives because Gemini is not set up for designs. The creatives use the standard design $archName.", block.str("message"))
        assertEquals("The creatives use the standard design $archName.", job.events.single { it.type == "stageFinished" && it.stage == "design" }.message)
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get())
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
        assertEquals(DesignMode.AI, app.campaigns.require(GOLDEN).designMode)
        assertEquals(emptyList(), job.events("providerCall"))
    }

    @Test
    fun `answers that are not designs end in a fallback after twelve calls, and the next production asks again`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("not-json") }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "nonePassed")
        assertEquals("None of the model's designs passed the checks. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(12, scripted.calls.get(), "three candidates, each asked once and three times again")
        assertEquals(
            1,
            job.events.count { it.type == "stageFinished" && it.stage == "ask" },
            "the inner stage finishes when nothing was made too"
        )
        assertTrue(
            job.events
                .single { it.type == "stageFinished" && it.stage == "ask" }
                .message
                .startsWith("Made 0 of 3 designs in ")
        )
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
        assertEquals(emptyList(), app.layouts.ids())
        app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(24, scripted.calls.get(), "a campaign with no made design is asked again")
    }

    // When no design passes, the standard designs are proved on the campaign and the first that passes at every size is
    // used.

    private fun proofOf(vararg problems: String) = PlanProof(problems.toList(), emptyList(), 68, 17, 2, 0, 0)

    private val catalog = builtInTemplates().map { it.id }

    private fun nameOf(id: String) = checkNotNull(builtInTemplate(id)).name

    @Test
    fun `when no design passes, the campaign's own standard design is proved first, and it is used when it passes at every size, with the message it always had`() = testApplication {
        val app = designApp(dir, ScriptedGemini { _, _, _ -> okRecorded("not-json") })
        val tried = CopyOnWriteArrayList<String>()
        app.layoutDesign.standardProver = { template, campaign -> tried += template.id; proveTemplate(template, campaign) }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "nonePassed")
        assertEquals(
            "None of the model's designs passed the checks. The creatives use the standard design $archName.",
            block.str("message")
        )
        assertEquals(listOf("arch"), tried, "the campaign's own design passed, so no other is proved")
    }

    @Test
    fun `when no design passes and the campaign's own standard design fails the proof, the others are proved in catalog order and the first that passes is used, and the job says which and why`() = testApplication {
        val app = designApp(dir, ScriptedGemini { _, _, _ -> okRecorded("not-json") })
        val tried = CopyOnWriteArrayList<String>()
        val others = catalog - "arch"
        val usedId = others[1]
        // The own design and the first of the others fail, the second of the others passes: the order is the campaign's
        // own, then the catalog's.
        app.layoutDesign.standardProver = { template, _ ->
            tried += template.id

            when (template.id) {
                "arch" -> proofOf("Square social 1080\u00D71080 (square, en and es-MX, campaign and limit copy): copy too close: cta and legal are 6.4 px apart")
                others[0] -> proofOf("Vertical story 1080\u00D71920 (tall, en, campaign copy): headline: the text does not fit its box")
                else -> proofOf()
            }
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "nonePassed", used = usedId)
        assertEquals(listOf("arch", others[0], usedId), tried)
        assertEquals(
            "None of the model's designs passed the checks. " +
                "The creatives use the standard design ${nameOf(usedId)}. " +
                "The standard designs were proved on this campaign in turn; those that failed are $archName: Square social 1080\u00D71080 (square, en and es-MX, campaign and limit copy): copy too close: cta and legal are 6.4 px apart; ${nameOf(others[0])}: Vertical story 1080\u00D71920 (tall, en, campaign copy): headline: the text does not fit its box. " +
                "The studio uses the first that passes at every size, ${nameOf(usedId)}, and the campaign's design is now it.",
            block.str("message")
        )
        // A creative follows the campaign's stored design, so the design that was proved is the campaign's now, and the
        // creatives are built in it.
        assertEquals(usedId, app.campaigns.require(GOLDEN).templateId)
        assertEquals(usedId, block.str("templateId"))
    }

    @Test
    fun `when no design passes and no standard design passes the proof, every one is proved, the creatives use the campaign's own as they always did, and the message says that none passes`() = testApplication {
        val app = designApp(dir, ScriptedGemini { _, _, _ -> okRecorded("not-json") })
        val tried = CopyOnWriteArrayList<String>()
        app.layoutDesign.standardProver = { template, _ -> tried += template.id; proofOf("the layout engine stopped before it could build this size") }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "nonePassed")
        assertEquals(
            listOf("arch") + (catalog - "arch"),
            tried,
            "the campaign's own first, then the others in catalog order"
        )
        val message = block.str("message")
        assertTrue(message.startsWith("None of the model's designs passed the checks. The creatives use the standard design $archName. No standard design passes the checks at every size for this campaign, so the studio kept the campaign's own ("), message)
        assertTrue(catalog.all { "${nameOf(it)}: the layout engine stopped" in message }, message)
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
    }

    @Test
    fun `a standard design whose proof throws is no design that passes, and the next is proved`() = testApplication {
        val app = designApp(dir, ScriptedGemini { _, _, _ -> okRecorded("not-json") })
        val usedId = (catalog - "arch").first()
        app.layoutDesign.standardProver = { template, _ -> if (template.id == "arch") error("the proof stopped") else proofOf() }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "nonePassed", used = usedId)
        assertTrue("$archName: the proof could not be run" in block.str("message"), block.str("message"))
        assertFalse("the proof stopped" in block.str("message"), "what an exception says is not told")
    }

    @Test
    fun `calls that all fail end in a fallback that tells the provider's sentence`() = testApplication {
        // The first three calls are the first tries of the three candidates, which are asked at once: all are held
        // until all three have been asked, so that none is answered before the others are on their way.
        val asked = AtomicInteger()
        val allAsked = CompletableDeferred<Unit>()
        val answered = AtomicBoolean(false)
        val beganAfterAnswer = AtomicInteger()
        val scripted = ScriptedGemini { call, _, _ ->
            if (answered.get())
                beganAfterAnswer.incrementAndGet()

            if (call <= 3) {
                if (asked.incrementAndGet() == 3)
                    allAsked.complete(Unit)

                allAsked.await()
            }

            answered.set(true)
            HttpReply(429, recordedAnswer("http-429-resource-exhausted"))
        }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "callsFailed")
        assertEquals("The model could not be asked: Gemini returned HTTP 429: Resource has been exhausted. The creatives use the standard design $archName.", block.str("message"))
        // A 429 is sent once and never tried again (GeminiLayoutWriter.sendLayout), and it stops the job's further
        // requests: one request for each of the three candidates asked at once, no repair.
        assertEquals(3, scripted.calls.get(), "one request for each of the three candidates asked at once, no retry and no repair")
        assertEquals(0, beganAfterAnswer.get(), "no request began after the first 429 was returned")
        assertEquals(
            setOf(1, 2, 3),
            scripted.inputs.map { candidateOf(it) }.toSet(),
            "a request was sent for each candidate"
        )
        assertEquals(
            3,
            job.events("warning").count { it.stage == "ask" && "was not made" in it.message },
            "each candidate is told as not made"
        )
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a production keeps asking the others after the first design is saved and stops them when the budget is over`() = testApplication {
        val jobId = CompletableDeferred<String>()
        val noneStoppedYet = CompletableDeferred<Boolean>()
        val scripted = ScriptedGemini { _, input, _ -> if (candidateOf(input) == 1) goodAnswerFor(input) else awaitCancellation() }
        val app = designApp(dir, scripted)
        // The timer is the budget's clock, driven by its own signals: it waits for the first saved design, records
        // whether the job holds a stopped candidate by then, and ends the budget with its three stops.
        app.layoutDesign.productionTimer = { due ->
            due.firstSaved.await()
            noneStoppedYet.complete(checkNotNull(app.jobRunner.find(jobId.await())).events("candidateStopped").isEmpty())
            due.noNewCalls.complete(Unit)
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val id = client.startedProduction(GOLDEN)
        jobId.complete(id)
        val job = app.awaitJob(id)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertTrue(noneStoppedYet.getCompleted(), "no candidate was stopped before the first design was saved")
        val budget = app.layoutDesign.designBudget.inWholeSeconds
        val design = job.designBlock()
        assertEquals("made", design.str("outcome"))
        assertEquals(1, design.getValue("index").jsonPrimitive.content.toInt())
        val stopped = job.events("candidateStopped").sortedBy { it.number("index") }
        assertEquals(listOf(2, 3), stopped.map { it.number("index") })

        for (event in stopped) {
            assertEquals("designReady", event.data!!.str("reason"))
            assertEquals(1, event.number("attempt"))
            assertTrue(event.data.containsKey("ms"), "the time the abandoned call had run is told")
            assertEquals("Layout ${event.number("index")} was stopped: the $budget s were over, and another design had passed the checks.", event.message)
        }

        val asked = job.events.single { it.type == "stageFinished" && it.stage == "ask" }.message
        assertTrue(Regex("Made 1 of 3 designs in [0-9]+ s\\. The $budget s were over, so the studio stopped asking for 2 more\\.").matches(asked), asked)
        assertEquals(
            "The creatives use ${layoutOf(app, design.str("templateId")).name}, the first design by Gemini that passed the checks.",
            job.events.single { it.type == "stageFinished" && it.stage == "design" }.message
        )
        assertTrue(
            job.events("providerCall").none { it.number("index") in 2..3 },
            "no call of a stopped candidate is told as a call that came back"
        )
        assertEquals(
            setOf(design.str("templateId")),
            templatesOfCreatives(app).values.toSet(),
            "every creative is built in the adopted design"
        )
    }

    @Test
    fun `a call on its way when the budget is over, and no more call may start, is not stopped, and lands and is saved before the calls on their way are abandoned`() = testApplication {
        val asked = AtomicInteger()
        val allAsked = CompletableDeferred<Unit>()
        val budgetOver = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ ->
            if (asked.incrementAndGet() == 3)
                allAsked.complete(Unit)

            if (candidateOf(input) == 1) {
                budgetOver.await()
                goodAnswerFor(input)
            } else
                awaitCancellation()
        }
        val app = designApp(dir, scripted)
        // Only noNewCalls is complete while the call of candidate 1 comes back; the other two stops follow its save.
        app.layoutDesign.productionTimer = { due ->
            allAsked.await()
            due.noNewCalls.complete(Unit)
            budgetOver.complete(Unit)
            due.firstSaved.await()
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get(), "no call was started after the budget was over")
        val design = job.designBlock()
        assertEquals("made", design.str("outcome"))
        assertEquals(1, design.getValue("index").jsonPrimitive.content.toInt())
        val saved = job.events("layoutSaved").single()
        assertEquals(1, saved.number("index"))
        assertEquals(1, saved.number("attempts"))
        val stopped = job.events("candidateStopped")
        assertEquals(listOf(2, 3), stopped.map { it.number("index") }.sorted(), "candidate 1 was not stopped in the window")
        assertEquals(setOf("designReady"), stopped.map { it.data!!.str("reason") }.toSet())
        assertTrue(stopped.all { job.events.indexOf(saved) < job.events.indexOf(it) }, "they were abandoned only after the save")
    }

    @Test
    fun `an answer refused after no new call may start is refused for good, with no asking again and no repair request`() = testApplication {
        val jobId = CompletableDeferred<String>()
        val calling = CompletableDeferred<Unit>()
        val budgetOver = CompletableDeferred<Unit>()
        val asked = AtomicInteger()
        val allAsked = CompletableDeferred<Unit>()
        // Candidate 1's answer comes back when no new call may start, and is one that could be repaired (not a design).
        val scripted = ScriptedGemini { _, input, _ ->
            if (asked.incrementAndGet() == 3)
                allAsked.complete(Unit)

            if (candidateOf(input) == 1) {
                budgetOver.await()
                okRecorded("not-json")
            } else
                awaitCancellation()
        }
        val app = designApp(dir, scripted)
        app.layoutDesign.productionTimer = { due ->
            allAsked.await()
            due.noNewCalls.complete(Unit)
            budgetOver.complete(Unit)
            val id = jobId.await()
            waitFor { checkNotNull(app.jobRunner.find(id)).events("layoutRefused").any { it.number("index") == 1 } }
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val id = client.startedProduction(GOLDEN)
        jobId.complete(id)
        val job = app.awaitJob(id)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.inputs.count { candidateOf(it) == 1 }, "one call for candidate 1, and no repair request")
        val refused = job.events("layoutRefused").single { it.number("index") == 1 }
        assertEquals(1, refused.number("attempt"))
        assertEquals(true, refused.data!!.getValue("final").jsonPrimitive.boolean, "refused for good")
        assertEquals(
            emptyList(),
            job.events("warning").filter { it.message.startsWith("Layout 1: asking again") },
            "nothing was asked again"
        )
        assertEquals(listOf(2, 3), job.events("candidateStopped").map { it.number("index") }.sorted(), "candidate 1 is refused, not stopped")
        assertEquals("fallback", job.designBlock().str("outcome"))
    }

    @Test
    fun `a production whose designs have not passed within the budget builds the standard design and says so`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> awaitCancellation() }
        val app = designApp(dir, scripted)
        app.layoutDesign.designBudget = 1.seconds
        app.layoutDesign.designLanding = 300.milliseconds
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val started = TimeSource.Monotonic.markNow()
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertTrue(started.elapsedNow() < 60.seconds, "the stage did not wait for calls that never answer: ${started.elapsedNow()}")
        val block = fellBack(app, job, "timeLimit")
        assertEquals("No design by the model passed the checks within 1 s, so the studio stopped asking. The creatives use the standard design $archName.", block.str("message"))
        val asked = job.events.single { it.type == "stageFinished" && it.stage == "ask" }.message
        assertTrue(Regex("Made 0 of 3 designs in [0-9]+ s\\. None had passed the checks within 1 s, so the studio stopped asking\\.").matches(asked), asked)
        val stopped = job.events("candidateStopped")
        assertEquals(listOf(1, 2, 3), stopped.map { it.number("index") }.sorted())
        assertEquals(setOf("timeLimit"), stopped.map { it.data!!.str("reason") }.toSet())
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
        assertEquals(emptyList(), app.layouts.ids())
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a production's budget starts after the photographs are located, so a locator slower than the budget does not use it up before the model is asked`() = testApplication {
        val scripted = conceptAnswers()
        // The seeded campaign's second product is a scene, so one locating call is made before any candidate is asked;
        // it answers after the whole budget has passed.
        val located = AtomicBoolean()
        val locate = ScriptedGemini { _, _, _ -> located.set(true); locateNotFound() }
        val app = picturesApp(dir, scripted, FakeGenerator(), locate = locate)
        // The timer is the budget's clock: it never fires, and tells whether the locating was over when it began.
        val startedAfterLocating = CompletableDeferred<Boolean>()
        app.layoutDesign.productionTimer = {
            startedAfterLocating.complete(located.get())
            awaitCancellation()
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, locate.calls.get(), "the scene was located")
        assertEquals(true, startedAfterLocating.getCompleted(), "the budget's clock started after the locating")
        assertTrue(scripted.calls.get() >= 1, "the model was asked after the locating")
        assertEquals("made", job.designBlock().str("outcome"))
        assertEquals(
            emptyList(),
            job.events("candidateStopped").filter { it.data!!.str("reason") == "timeLimit" },
            "no candidate was stopped by a budget that the locator had used"
        )
    }

    @Test
    fun `a campaign whose legal line is marked required is not asked for a design and falls back`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = true) }))
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "legalRequired")
        assertEquals("The model cannot design creatives while the legal line is marked required. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get())
    }

    @Test
    fun `with 200 designs stored and every one used by a campaign none is asked for and the production falls back`() = testApplication {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        val app = designApp(dir, scripted, built = built)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "limit")
        assertEquals("No design was made because 200 made designs are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get())
        assertEquals(200, app.layouts.ids().size)
    }

    @Test
    fun `a design the campaign has that was deleted gives a warning and a new design, and without a key the standard design of the brand kit`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val first = app.awaitJob(client.startedProduction(GOLDEN))
        val gone = first.designBlock().str("templateId")
        withContext(Dispatchers.IO) { Files.delete(app.workspace.root.resolve("layouts/$gone.json")) }
        // The round is not this test's subject: with the finished jobs removed, the second request is asked the first
        // round's concepts again.
        app.jobs.removeFinished(GOLDEN)
        val second = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        val warning = second.events("warning").first { it.stage == "design" }
        assertEquals("The campaign's design is no longer there.", warning.message)
        assertEquals("unusable", warning.data!!.str("reason"))
        assertEquals(gone, warning.data.str("templateId"))
        assertEquals(6, scripted.calls.get())
        val adopted = second.designBlock().str("templateId")
        assertNotEquals(gone, adopted)
        assertEquals(adopted, app.campaigns.require(GOLDEN).templateId)
        assertEquals(setOf(adopted), templatesOfCreatives(app).values.toSet())

        // The same with no key: nothing can be asked, so the brand kit's own standard design replaces the one that is
        // gone, in the campaign.
        val unkeyed = designApp(dir, conceptAnswers(), key = null, folder = "no-key")
        unkeyed.asAi(GOLDEN)
        unkeyed.campaigns.write(unkeyed.campaigns.require(GOLDEN).copy(templateId = gone))
        val third = unkeyed.pipelineRunner.start(
            GOLDEN,
            ProduceRequest(formatIds = listOf("social-square"), provider = "placeholder")
        )
        val job = unkeyed.awaitJob(third.id)
        assertEquals(
            "The campaign's design is no longer there.",
            job.events("warning").first { it.stage == "design" }.message
        )
        val block = fellBack(unkeyed, job, "unavailable", used = unkeyed.brands.readBrand("migasol")!!.template)
        assertEquals(DesignMode.AI, unkeyed.campaigns.require(GOLDEN).designMode)
        assertEquals(block.str("templateId"), unkeyed.campaigns.require(GOLDEN).templateId, "what is stored is what was built")
    }

    @Test
    fun `a design file that is not the one that was checked is told as one that cannot be read, and the stage makes a new design`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        val id = app.layouts.newId()
        withContext(Dispatchers.IO) {
            Files.createDirectories(app.workspace.root.resolve("layouts"))
            Files.writeString(
                app.workspace.root.resolve("layouts/$id.json"),
                madeLayoutFile(
                    id,
                    "accepted",
                    recordedText("good-split-window"),
                    name = "Hand Made",
                    templateDigest = "0".repeat(64)
                ).replace("migasol-golden-mornings", "gone-campaign")
            )
        }
        app.asAi(GOLDEN)
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val warning = job.events("warning").first { it.stage == "design" }
        assertEquals("The campaign's design \"Hand Made\" cannot be read: ${staleLayoutProblem("the campaign it was made for no longer exists")}.", warning.message)
        assertEquals("made", job.designBlock().str("outcome"))
        assertNotEquals(id, app.campaigns.require(GOLDEN).templateId)
    }

    @Test
    fun `designs that were all rejected while the model was asked, for a campaign whose own design is gone, end in the standard design of the brand and not in a failed job`() = testApplication {
        lateinit var app: StudioApp
        val rejectedAt = AtomicBoolean()
        val rejected = mutableListOf<String>()
        // Candidate 3 is asked with the other two: it waits until both are saved, rejects every saved design, and is
        // itself no design.
        val scripted = ScriptedGemini { _, input, _ ->
            when (candidateOf(input)) {
                3 -> {
                    if (rejectedAt.compareAndSet(false, true)) {
                        withTimeout(60.seconds) { while (app.layouts.ids().size < 2) delay(10.milliseconds) }
                        app.layouts.ids().forEach { id -> app.layoutLibrary.reject(id); rejected += id }
                    }

                    okRecorded("not-json")
                }
                else -> goodAnswerFor(input)
            }
        }
        app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val gone = app.layouts.newId()
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = gone))
        val standard = app.brands.readBrand("migasol")!!.template
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(2, rejected.size, "the two designs that passed were rejected before the third candidate was answered")
        val block = fellBack(app, job, "changed", used = standard)
        assertEquals("The campaign's design or its new designs changed while the model was designing, so none was used. The creatives use the standard design ${builtInTemplate(standard)!!.name}.", block.str("message"))
        assertEquals(rejected.sorted(), block.getValue("candidates").jsonArray.map { it.jsonPrimitive.content }.sorted())
        assertEquals("The campaign's design is no longer there.", job.events("warning").first { it.stage == "design" }.message)
        assertEquals(standard, app.campaigns.require(GOLDEN).templateId, "what is stored is what was built")
        assertEquals(setOf(LayoutStatus.REJECTED), app.layouts.ids().map { layoutOf(app, it).status }.toSet())
    }

    @Test
    fun `a campaign whose legal line is marked required while the model designs falls back with the legal reason, and the designs stay candidates`() = testApplication {
        lateinit var app: StudioApp
        val marked = AtomicBoolean()
        val scripted = ScriptedGemini { _, input, _ ->
            if (marked.compareAndSet(false, true))
                app.campaigns.require(GOLDEN).let { c -> app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = true) })) }

            goodAnswerFor(input)
        }
        app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "legalRequired")
        assertEquals("The model cannot design creatives while the legal line is marked required. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(3, scripted.calls.get())
        assertEquals(3, block.getValue("candidates").jsonArray.size)
        assertEquals(
            setOf(LayoutStatus.CANDIDATE),
            app.layouts.ids().map { layoutOf(app, it).status }.toSet(),
            "no design was adopted"
        )
        assertEquals("arch", app.campaigns.require(GOLDEN).templateId)
    }

    @Test
    fun `a key that only the prompt of the third design holds stops the stage before any design is asked for`() = testApplication {
        val scripted = conceptAnswers()
        // "Picture large and central" is the position sentence of the third candidate's concept only; as a configured
        // value (the other provider's, whose shape no key of Gemini's needs) it is in no other prompt.
        val app = designApp(dir, scripted, extra = mapOf("OPENAI_API_KEY" to "Picture large and central"))
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "keyInBrief")
        assertEquals("Nothing was sent to the model because the brief holds the provider key. Remove it from the brief. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(0, scripted.calls.get(), "nothing was sent")
        assertEquals(emptyList(), app.layouts.ids())
    }

    @Test
    fun `a design that passed but could not be stored, with the other answers refused, is told as the limit and not as designs that failed the checks`() = testApplication {
        lateinit var app: StudioApp
        val full = AtomicBoolean()
        // Candidate 1 passes, and the last place is taken while it is asked; the other two are not designs.
        val scripted = ScriptedGemini { _, input, _ ->
            if (candidateOf(input) != 1)
                return@ScriptedGemini okRecorded("not-json")

            if (full.compareAndSet(false, true))
                app.storeUsedDesigns(1)

            goodAnswerFor(input)
        }
        app = designApp(dir, scripted)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val block = fellBack(app, job, "limit")
        assertEquals("No design was made because 200 made designs are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. The creatives use the standard design $archName.", block.str("message"))
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
    }

    // Canceling, and a person who changes the design meanwhile.

    @Test
    fun `a production cancelled while the model is asked leaves the campaign as it was, keeps the designs that had passed as candidates and imports nothing`() = testApplication {
        val release = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ ->
            if (candidateOf(input) == 1) goodAnswerFor(input) else { release.await(); goodAnswerFor(input) }
        }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val before = app.campaigns.require(GOLDEN)
        val jobId = client.startedProduction(GOLDEN)
        waitFor { app.jobRunner.find(jobId)?.events?.any { it.type == "layoutSaved" } == true }
        assertTrue(app.designRegistry.isDesigning(GOLDEN))
        assertEquals(HttpStatusCode.OK, client.postJson("/api/jobs/$jobId/cancel", "").status)
        val job = app.awaitJob(jobId)
        release.complete(Unit)
        assertEquals(JobStatus.CANCELLED, job.status)
        waitFor { !app.designRegistry.isDesigning(GOLDEN) }
        assertEquals(before, app.campaigns.require(GOLDEN), "the campaign was not changed")
        val ids = app.layouts.ids()
        assertTrue(ids.isNotEmpty())
        assertEquals(setOf(LayoutStatus.CANDIDATE), ids.map { layoutOf(app, it).status }.toSet())
        assertEquals(emptyList(), app.documents.keys(GOLDEN), "no creative was imported")
    }

    @Test
    fun `a person who chooses a standard design while the model is asked keeps it, and the designs stay candidates`() = testApplication {
        val asked = CompletableDeferred<Unit>()
        val changed = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ ->
            asked.complete(Unit)
            changed.await()
            goodAnswerFor(input)
        }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val jobId = client.startedProduction(GOLDEN)
        asked.await()
        val view = client.getJson("/api/campaigns/$GOLDEN")
        val body = buildJsonObject {
            put("baseRevision", view.getValue("campaign").jsonObject.getValue("revision"))
            put("campaign", view.getValue("campaign").jsonObject.with("templateId" to JsonPrimitive("diagonal")))
        }
        assertEquals(HttpStatusCode.OK, client.putJson("/api/campaigns/$GOLDEN", body.toString()).status)
        assertEquals(
            DesignMode.STANDARD,
            app.campaigns.require(GOLDEN).designMode,
            "choosing a standard design takes the campaign out of the model's hands"
        )
        changed.complete(Unit)
        val job = app.awaitJob(jobId)
        val block = fellBack(app, job, "changed", used = "diagonal")
        assertEquals(3, block.getValue("candidates").jsonArray.size)
        assertEquals("The campaign's design or its new designs changed while the model was designing, so none was used. The creatives use the standard design ${builtInTemplate("diagonal")!!.name}.", block.str("message"))
        assertEquals("diagonal", app.campaigns.require(GOLDEN).templateId)
        assertEquals(setOf(LayoutStatus.CANDIDATE), app.layouts.ids().map { layoutOf(app, it).status }.toSet())
    }

    // One job at a time.

    @Test
    fun `a production that would ask for a design is refused while layouts are being made`() = testApplication {
        val release = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ -> release.await(); goodAnswerFor(input) }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val layoutsJob = client.startLayouts(GOLDEN, "{\"count\":1}")
        val refused = assertError(client.startProduction(GOLDEN), HttpStatusCode.Conflict, "conflict")
        assertEquals("Designs are being made for this campaign. Wait for that to finish, or cancel it, and produce again.", refused.str("message"))
        assertEquals(
            emptyList(),
            app.jobs.forCampaign(GOLDEN).filter { it.kind == JobKind.PRODUCE },
            "no production was queued"
        )
        // A production that asks for no design is not held back by it.
        val kept = client.startProduction(GOLDEN, placeholderBody("\"design\":\"keep\""))
        assertEquals(HttpStatusCode.Accepted, kept.status)
        release.complete(Unit)
        app.awaitJob(layoutsJob)
        // Both jobs end before the workspace is removed.
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(kept.bodyAsText().obj().str("jobId")).status)
    }

    @Test
    fun `layouts cannot be asked for while a production that will ask for a design waits for its turn, and a production cancelled while it waited no longer stops them`() = testApplication {
        val release = CompletableDeferred<Unit>()
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        // Two jobs of another campaign hold both places, so the production of this one is queued.
        val blockers = List(app.jobRunner.maxConcurrent) { app.jobRunner.submit(JobKind.EXPORT, "other-campaign", buildJsonObject {}) { release.await(); null } }
        waitFor { blockers.all { app.jobRunner.find(it.id)?.status == JobStatus.RUNNING } }
        val production = client.startedProduction(GOLDEN)
        assertEquals(JobStatus.QUEUED, app.jobRunner.find(production)!!.status)
        assertTrue(
            app.designRegistry.isDesigning(GOLDEN),
            "a production that will ask for a design is designing from the moment it is queued"
        )
        val refused = assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"), HttpStatusCode.Conflict, "conflict")
        assertEquals("The production of this campaign is making its design. Wait for it to finish, or cancel it.", refused.str("message"))
        assertEquals(
            emptyList(),
            app.jobs.forCampaign(GOLDEN).filter { it.kind == JobKind.DESIGN_LAYOUT },
            "no layouts were queued"
        )

        assertEquals(HttpStatusCode.OK, client.postJson("/api/jobs/$production/cancel", "").status)
        assertEquals(JobStatus.CANCELLED, app.awaitJob(production).status)
        assertFalse(app.designRegistry.isDesigning(GOLDEN), "a production that ended before it started is not designing")
        val layouts = client.startLayouts(GOLDEN, "{\"count\":1}")
        release.complete(Unit)
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(layouts).status)
        assertEquals(1, scripted.calls.get(), "only the layouts asked the model, the production that was cancelled did not")
    }

    @Test
    fun `layouts cannot be asked for while a production makes the design, and a second production is refused as before`() = testApplication {
        val release = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ -> release.await(); goodAnswerFor(input) }
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val production = client.startedProduction(GOLDEN)
        waitFor { app.designRegistry.isDesigning(GOLDEN) }
        val refused = assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"), HttpStatusCode.Conflict, "conflict")
        assertEquals("The production of this campaign is making its design. Wait for it to finish, or cancel it.", refused.str("message"))
        assertError(client.startProduction(GOLDEN), HttpStatusCode.Conflict, "conflict")
        release.complete(Unit)
        val job = app.awaitJob(production)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        waitFor { !app.designRegistry.isDesigning(GOLDEN) }
        assertEquals(3, scripted.calls.get(), "neither refused request asked the model")
    }
}
