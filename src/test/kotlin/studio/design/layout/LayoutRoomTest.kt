package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.conceptAnswers
import io.github.clacy44.creative.studio.design.designApp
import io.github.clacy44.creative.studio.design.designBlock
import io.github.clacy44.creative.studio.design.library.LAYOUTS_LOCK
import io.github.clacy44.creative.studio.design.library.SavedCandidate
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.S3_BUCKET_SETTING
import io.github.clacy44.creative.studio.workspace.S3_PREFIX_SETTING
import io.github.clacy44.creative.studio.workspace.nowIso
import io.github.clacy44.creative.studio.workspace.openWorkspace
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Room for a new made design: the store keeps 200, and when it is full a new design removes one that nothing uses (the
 * oldest rejected, then the oldest unused candidate, then the oldest unused accepted one) instead of being refused. No
 * provider is called except through the scripted one of the tests that make a design.
 */
@Tag("slow")
class LayoutRoomTest {
    @TempDir
    lateinit var dir: Path

    private val answers = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }

    private fun app() = layoutApp(dir, answers)

    private fun removeOne(app: StudioApp, keep: Set<String> = emptySet()): List<RemovedDesign>? =
        runBlocking {
            app.workspace.withCampaignLock(LAYOUTS_LOCK) {
                LayoutRoom(
                    layouts = app.layouts,
                    campaigns = app.campaigns,
                    documents = app.documents,
                    jobRunner = app.jobRunner
                ).makeRoom(keep)
            }
        }

    private fun madeLayout(id: String, status: LayoutStatus, at: String, jobId: String? = null) = MadeLayout(
        id = id,
        name = "Layout $id",
        idea = "x",
        status = status,
        plan = JsonObject(emptyMap()),
        source = LayoutSource.FILE,
        provenance = LayoutProvenance(
            promptVersion = PROMPT_VERSION,
            jobId = jobId,
            campaignId = GOLDEN,
            brandId = "migasol",
            attempts = 0,
            createdAt = at
        ),
        proof = LayoutProofRecord(0, 0, 0, 0, 0)
    )

    private fun choose(
        layouts: List<MadeLayout>,
        used: Set<String> = emptySet(),
        running: Set<String> = emptySet(),
        keep: Set<String> = emptySet()
    ): String? = chooseForRemoval(layouts, { it.id in used }, { it.id in running }, keep)?.id

    // The limit.

    @Test
    fun `the store keeps at most 200 made designs`() {
        assertEquals(200, MAX_MADE_LAYOUTS)
    }

    // What is removed, and in which order (the choice itself).

    @Test
    fun `a rejected design goes before a candidate, and a candidate before an accepted design, whatever their ages`() {
        val accepted = madeLayout("made-aaaaaaaa", LayoutStatus.ACCEPTED, "2026-01-01T00:00:01Z")
        val candidate = madeLayout("made-bbbbbbbb", LayoutStatus.CANDIDATE, "2026-01-01T00:00:02Z")
        val rejected = madeLayout("made-cccccccc", LayoutStatus.REJECTED, "2026-01-01T00:00:03Z")
        assertEquals("made-cccccccc", choose(listOf(accepted, candidate, rejected)))
        assertEquals("made-bbbbbbbb", choose(listOf(accepted, candidate)))
        assertEquals("made-aaaaaaaa", choose(listOf(accepted)))
        assertNull(choose(emptyList()))
    }

    @Test
    fun `within a group the oldest goes first, by the time and not by the way the date is written`() {
        // As text "...:00Z" sorts after "...:00.5Z", although it is half a second older.
        val older = madeLayout("made-bbbbbbbb", LayoutStatus.REJECTED, "2026-01-01T00:00:00Z")
        val newer = madeLayout("made-aaaaaaaa", LayoutStatus.REJECTED, "2026-01-01T00:00:00.5Z")
        assertEquals("made-bbbbbbbb", choose(listOf(newer, older)))
        // The same time: the lower id.
        val twin = madeLayout("made-aaaaaaa0", LayoutStatus.REJECTED, "2026-01-01T00:00:00Z")
        assertEquals("made-aaaaaaa0", choose(listOf(older, twin)))
        // A date that cannot be read counts as the oldest.
        val undated = madeLayout("made-zzzzzzzz", LayoutStatus.REJECTED, "yesterday")
        assertEquals("made-zzzzzzzz", choose(listOf(older, undated)))
    }

    @Test
    fun `a design a campaign uses is never chosen, and the next oldest goes instead`() {
        val oldest = madeLayout("made-aaaaaaaa", LayoutStatus.CANDIDATE, "2026-01-01T00:00:01Z")
        val next = madeLayout("made-bbbbbbbb", LayoutStatus.CANDIDATE, "2026-01-01T00:00:02Z")
        assertEquals("made-bbbbbbbb", choose(listOf(oldest, next), used = setOf("made-aaaaaaaa")))
        assertNull(choose(listOf(oldest, next), used = setOf("made-aaaaaaaa", "made-bbbbbbbb")))
        // A used design is kept even when it is the only rejected one: the group below it is chosen from.
        val rejectedAndUsed = madeLayout("made-cccccccc", LayoutStatus.REJECTED, "2026-01-01T00:00:00Z")
        assertEquals("made-aaaaaaaa", choose(listOf(rejectedAndUsed, oldest, next), used = setOf("made-cccccccc")))
    }

    @Test
    fun `a design of a job that is still running is never chosen, unless it was rejected, and the one asked to be kept is never chosen`() {
        val candidate = madeLayout("made-aaaaaaaa", LayoutStatus.CANDIDATE, "2026-01-01T00:00:01Z", jobId = "job_1")
        val accepted = madeLayout("made-bbbbbbbb", LayoutStatus.ACCEPTED, "2026-01-01T00:00:02Z", jobId = "job_1")
        val finished = madeLayout("made-cccccccc", LayoutStatus.CANDIDATE, "2026-01-01T00:00:03Z", jobId = "job_0")
        assertEquals(
            "made-cccccccc",
            choose(listOf(candidate, accepted, finished), running = setOf("made-aaaaaaaa", "made-bbbbbbbb"))
        )
        assertNull(choose(listOf(candidate, accepted), running = setOf("made-aaaaaaaa", "made-bbbbbbbb")))
        val rejected = madeLayout("made-dddddddd", LayoutStatus.REJECTED, "2026-01-01T00:00:04Z", jobId = "job_1")
        assertEquals(
            "made-dddddddd",
            choose(listOf(candidate, rejected), running = setOf("made-aaaaaaaa", "made-dddddddd"))
        )
        assertEquals("made-aaaaaaaa", choose(listOf(candidate, finished), keep = setOf("made-cccccccc")))
        assertNull(choose(listOf(candidate), keep = setOf("made-aaaaaaaa")))
    }

    // The store: one design at a time, in that order, and nothing that is used.

    @Test
    fun `a full store removes the oldest rejected design, then the oldest unused candidate, then the oldest unused accepted one, one for each new design`() {
        val app = app()
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 6)
        // Stored in an order that is not the order of their ages.
        app.storeDesign("accepted new", LayoutStatus.ACCEPTED, designTime(5_001))
        app.storeDesign("candidate new", LayoutStatus.CANDIDATE, designTime(4_001))
        app.storeDesign("rejected new", LayoutStatus.REJECTED, designTime(3_001))
        app.storeDesign("accepted old", LayoutStatus.ACCEPTED, designTime(5_000))
        app.storeDesign("candidate old", LayoutStatus.CANDIDATE, designTime(4_000))
        app.storeDesign("rejected old", LayoutStatus.REJECTED, designTime(3_000))
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        val removedInOrder = mutableListOf<String>()
        repeat(6) {
            val removed = assertNotNull(removeOne(app))
            assertEquals(1, removed.size, "one design is removed to make room for one")
            removedInOrder += removed.single().name
            assertEquals(MAX_MADE_LAYOUTS - 1, app.layouts.ids().size)
            app.storeUsedDesigns(1)
        }
        assertEquals(
            listOf("rejected old", "rejected new", "candidate old", "candidate new", "accepted old", "accepted new"),
            removedInOrder
        )
        assertNull(removeOne(app), "every design left is used by a campaign")
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size, "and none was removed when none could be")
    }

    @Test
    fun `nothing is removed when the store has room`() {
        val app = app()
        app.storeDesign("rejected", LayoutStatus.REJECTED, designTime(1))
        assertEquals(emptyList(), removeOne(app)!!.map { it.name })
        assertEquals(1, app.layouts.ids().size)
    }

    @Test
    fun `a design a campaign uses is never removed, however old and whatever its status, and a file that cannot be read is never removed`() {
        val app = app()
        val used = app.storeUsedDesigns(MAX_MADE_LAYOUTS - 2)
        val oldRejectedButUsed = app.storeDesign("rejected but used", LayoutStatus.REJECTED, designTime(0))
        app.useDesign(oldRejectedButUsed)
        Files.writeString(app.workspace.resolve("layouts", "made-zzzzzzzz.json"), "this is not a layout")
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertNull(removeOne(app))
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertTrue((used + oldRejectedButUsed + "made-zzzzzzzz").all { it in app.layouts.ids() })
        // A candidate that nothing uses is then the one that goes.
        val unused = app.storeDesign("unused", LayoutStatus.CANDIDATE, designTime(9_999))
        Files.delete(app.workspace.resolve("layouts", "made-zzzzzzzz.json"))
        assertEquals(listOf("unused"), removeOne(app)!!.map { it.name })
        assertFalse(unused in app.layouts.ids())
    }

    @Test
    fun `a design that a creative was switched to by hand is never removed`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val imported = client.postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
        assertEquals(HttpStatusCode.Created, imported.status, imported.bodyAsText())
        val id = imported.bodyAsText().obj().str("id")
        assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$id/accept", "").status)
        client.builtSquare()
        val rebuilt = client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}")
        assertEquals(HttpStatusCode.OK, rebuilt.status, rebuilt.bodyAsText())
        assertTrue(app.campaigns.all().none { it.templateId == id }, "no campaign names it: only a creative does")
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 2)
        // The control: an older accepted design that nothing uses is the one that goes.
        app.storeDesign("control", LayoutStatus.ACCEPTED, designTime(0))
        assertEquals(listOf("control"), removeOne(app)!!.map { it.name })
        app.storeUsedDesigns(1)
        assertNull(removeOne(app))
        assertTrue(id in app.layouts.ids())
    }

    @Test
    fun `a candidate of a job that is still running is never removed, and may be once the job has finished`() = runBlocking {
        val app = app()
        val finish = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val job = app.jobRunner.submit(JobKind.DESIGN_LAYOUT, GOLDEN, JsonObject(emptyMap())) {
            started.complete(Unit)
            finish.await()
            JsonObject(emptyMap())
        }
        started.await()
        assertTrue(app.jobRunner.isActive(job.id))
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 2)
        val candidate = app.storeDesign(
            "made by the running job",
            LayoutStatus.CANDIDATE,
            designTime(0),
            jobId = job.id
        )
        val accepted = app.storeDesign(
            "accepted from the running job",
            LayoutStatus.ACCEPTED,
            designTime(1),
            jobId = job.id
        )
        assertNull(removeOne(app), "neither a candidate nor an accepted design of a running job may go")
        assertTrue(candidate in app.layouts.ids() && accepted in app.layouts.ids())
        finish.complete(Unit)
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(job.id).status)
        assertFalse(app.jobRunner.isActive(job.id))
        assertEquals(listOf("made by the running job"), removeOne(app)!!.map { it.name })
        assertTrue(candidate !in app.layouts.ids() && accepted in app.layouts.ids())
    }

    // The refusal that stands, and its sentence.

    @Test
    fun `when no design can be removed a new one is refused with the sentence that says why, and nothing is written or removed`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.storeUsedDesigns(MAX_MADE_LAYOUTS)
        assertFalse(app.layoutLibrary.hasRoom())
        val refused = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        )
        val message = assertError(refused, HttpStatusCode.Conflict, "layout_limit").str("message")
        assertTrue(message.startsWith("200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign"), message)
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertEquals(0, answers.calls.get())
        // The refusal of saving itself: the same, with nothing written.
        val (accepted, proof) = prepared(app)
        val unsaved = app.layoutLibrary.saveCandidate(
            app.layouts.newId(),
            accepted,
            proof,
            LayoutSource.MODEL,
            provenance()
        )
        assertNull(unsaved)
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
    }

    // The removal is said.

    @Test
    fun `an imported plan that made room says which design was removed in its reply, and the design is gone`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        val oldest = app.storeDesign("Oldest Unused", LayoutStatus.REJECTED, designTime(0))
        val response = client.postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val notes = response.bodyAsText().obj().getValue("proof").jsonObject.getValue("notes").jsonArray.map { it.jsonPrimitive.content }
        assertTrue("The oldest unused made design, Oldest Unused, was removed to make room for a new one." in notes, notes.toString())
        assertFalse(oldest in app.layouts.ids())
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        // A reply that made no room says nothing of the kind.
        app.layouts.delete(app.layouts.ids().first { app.layouts.peek(it)?.status == LayoutStatus.CANDIDATE })
        val second = client.postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
        assertEquals(HttpStatusCode.Created, second.status, second.bodyAsText())
        assertTrue(second.bodyAsText().obj().getValue("proof").jsonObject.getValue("notes").jsonArray.none { "was removed to make room" in it.jsonPrimitive.content })
    }

    @Test
    fun `a New layout job that made room carries a warning event that names the design, before the layoutSaved event`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        val oldest = app.storeDesign("Oldest Unused", LayoutStatus.CANDIDATE, designTime(0))
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val warning = job.events("warning").single()
        assertEquals("The oldest unused made design, Oldest Unused, was removed to make room for a new one.", warning.message)
        assertEquals(oldest, warning.data!!.getValue("removedLayoutId").jsonPrimitive.content)
        assertTrue(
            job.events.indexOf(warning) < job.events.indexOf(job.events("layoutSaved").single()),
            "the warning comes before the layout it made room for"
        )
        assertFalse(oldest in app.layouts.ids())
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
    }

    @Test
    fun `a production that made room carries the warning in its job, and still adopts the design it made`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        application { studioModule(app) }
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        val oldest = app.storeDesign("Oldest Unused", LayoutStatus.REJECTED, designTime(0))
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val sentences = job.events("warning").map { it.message }
        assertTrue("The oldest unused made design, Oldest Unused, was removed to make room for a new one." in sentences, sentences.toString())
        assertEquals("made", job.designBlock().str("outcome"))
        assertFalse(oldest in app.layouts.ids())
        assertTrue(app.layouts.ids().size <= MAX_MADE_LAYOUTS)
    }

    // Two writers at once.

    private suspend fun prepared(app: StudioApp): Pair<AcceptedPlan, PlanProof> {
        val secrets = app.providerService.secretValues()
        val gated = gateLayout(recordedText("good-split-window"), app.layouts.newId(), secrets)
        val accepted = (gated as PlanResult.Ok).value
        return accepted to app.layoutLibrary.prove(accepted, app.layoutContexts.layoutContext(GOLDEN))
    }

    private fun provenance(jobId: String? = null) =
        LayoutProvenance(
            promptVersion = PROMPT_VERSION,
            jobId = jobId,
            campaignId = GOLDEN,
            brandId = "migasol",
            attempts = 0,
            createdAt = nowIso()
        )

    @Test
    fun `sixteen designs saved at once into a full store remove sixteen different designs, the oldest sixteen, and the count never passes 200`() = runBlocking {
        // Every write and delete of a design holds the layouts lock, so a count of the files taken at the moment a new
        // design is moved into place is exact; a folder listing taken outside the lock is not one moment of the folder.
        val layoutsFolder = dir.resolve("workspace").resolve("layouts").toAbsolutePath().normalize()
        val most = AtomicInteger()
        val newDesigns = AtomicInteger()
        val app = layoutApp(dir, answers, move = { from, to ->
            val name = to.fileName.toString()

            if (to.parent?.toAbsolutePath()?.normalize() == layoutsFolder && name.endsWith(".json") && isMadeLayoutId(name.removeSuffix(".json")) && !Files.exists(to)) {
                val present = Files.list(layoutsFolder).use { files ->
                    files.filter { it.fileName.toString().endsWith(".json") && isMadeLayoutId(it.fileName.toString().removeSuffix(".json")) }.count().toInt()
                }
                most.accumulateAndGet(present + 1, ::maxOf)
                newDesigns.incrementAndGet()
            }

            replaceFile(from, to)
        })
        repeat(MAX_MADE_LAYOUTS) { n -> app.storeDesign("Old $n", LayoutStatus.REJECTED, designTime(n)) }
        val (accepted, proof) = prepared(app)
        val results = (1..16).map { async(Dispatchers.Default) { app.layoutLibrary.saveCandidate(app.layouts.newId(), accepted, proof, LayoutSource.MODEL, provenance()) } }.awaitAll()
        assertTrue(results.all { it != null }, "every one of them found room")
        val removed = results.flatMap { it!!.removed }
        assertEquals(16, removed.size)
        assertEquals(16, removed.map { it.id }.toSet().size, "no design was removed twice")
        assertEquals((0 until 16).map { "Old $it" }.toSet(), removed.map { it.name }.toSet(), "the oldest sixteen went")
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertTrue(most.get() <= MAX_MADE_LAYOUTS, "the count was never above the limit: $most")
        assertEquals(MAX_MADE_LAYOUTS + 16, newDesigns.get(), "the check saw every new design written, the stored ones and the sixteen saved")
        assertEquals(16, app.layouts.ids().count { app.layouts.peek(it)?.status == LayoutStatus.CANDIDATE })
    }

    @Test
    fun `ten designs saved at once where only three can go save three, refuse seven, and remove nothing that is used`() = runBlocking {
        val app = app()
        val used = app.storeUsedDesigns(MAX_MADE_LAYOUTS - 3)
        repeat(3) { n -> app.storeDesign("Free $n", LayoutStatus.CANDIDATE, designTime(n)) }
        val (accepted, proof) = prepared(app)
        // The ten are the candidates of one job that is still running, so a design saved by one of them is not one that
        // another may remove.
        val finish = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val job = app.jobRunner.submit(JobKind.DESIGN_LAYOUT, GOLDEN, JsonObject(emptyMap())) {
            started.complete(Unit)
            finish.await()
            JsonObject(emptyMap())
        }
        started.await()
        val results = (1..10).map { async(Dispatchers.Default) { app.layoutLibrary.saveCandidate(app.layouts.newId(), accepted, proof, LayoutSource.MODEL, provenance(job.id)) } }.awaitAll()
        finish.complete(Unit)
        assertEquals(3, results.count { it != null })
        assertEquals(7, results.count { it == null })
        assertEquals(
            setOf("Free 0", "Free 1", "Free 2"),
            results.asSequence().filterNotNull().flatMap { it.removed }.map { it.name }.toSet()
        )
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertTrue(used.all { it in app.layouts.ids() })
    }

    @Test
    fun `a design that a campaign adopted while a save waited for the lock is not the one that is removed`() = runBlocking {
        val app = app()
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        val adopted = app.storeDesign("adopted a moment before", LayoutStatus.CANDIDATE, designTime(0))
        val (accepted, proof) = prepared(app)
        lateinit var saving: Deferred<SavedCandidate?>
        coroutineScope {
            app.workspace.withCampaignLock(LAYOUTS_LOCK) {
                saving = this@coroutineScope.async(Dispatchers.Default) {
                    app.layoutLibrary.saveCandidate(app.layouts.newId(), accepted, proof, LayoutSource.MODEL, provenance())
                }
                delay(300.milliseconds)
                // What an adoption writes, under the lock: the campaign now names the design.
                app.useDesign(adopted)
            }
        }
        assertNull(saving.await(), "the only design that could go is used now, so the new one is refused")
        assertTrue(adopted in app.layouts.ids())
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
    }

    // The mirror (S3).

    private val bucket = MemoryObjectStore()

    private fun mirrored(): StudioApp {
        val root = dir.resolve("mirrored")
        val ws = openWorkspace(
            root,
            mapOf(S3_BUCKET_SETTING to "my-bucket", S3_PREFIX_SETTING to "proofset"),
            openStore = { bucket }
        )
        return StudioApp(StudioConfig(root, DEFAULT_PORT, null, examplesFolder), emptyMap(), workspace = ws)
    }

    @Test
    fun `a design removed to make room leaves the bucket as DELETE of a design does, and a refusal of the bucket removes nothing`() {
        val app = mirrored()
        val ids = (0 until MAX_MADE_LAYOUTS).map { n -> app.storeDesign("Old $n", LayoutStatus.REJECTED, designTime(n)) }
        val keyOf = { id: String -> "proofset/layouts/$id.json" }
        assertTrue(ids.all { bucket.bytes(keyOf(it)) != null })
        bucket.refusing = { operation, _ -> if (operation == "delete") ObjectStoreException(StoreProblem.OFFLINE, "AWS cannot be reached. Check the network connection and try again.") else null }
        assertFailsWith<ObjectStoreException> { removeOne(app) }
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size, "the file stays when the bucket refuses")
        assertNotNull(bucket.bytes(keyOf(ids[0])))
        bucket.refusing = { _, _ -> null }
        val removed = removeOne(app)!!.single()
        assertEquals(ids[0], removed.id)
        assertNull(bucket.bytes(keyOf(ids[0])), "the object is gone from the bucket")
        assertFalse(Files.exists(app.workspace.resolve("layouts", "${ids[0]}.json")), "and the file from the folder")
        assertTrue(ids.drop(1).all { bucket.bytes(keyOf(it)) != null })
    }
}
