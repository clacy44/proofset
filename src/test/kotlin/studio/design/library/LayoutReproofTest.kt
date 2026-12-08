package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.madeLayoutFile
import io.github.clacy44.creative.studio.design.layout.recordedPlan
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.model.ImportLayoutRequest
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.Reproof
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.design.store.templateDigest
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.run.DesignChoice
import io.github.clacy44.creative.studio.run.DesignStep
import io.github.clacy44.creative.studio.run.campaignDesign
import io.github.clacy44.creative.studio.run.describeDesign
import io.github.clacy44.creative.studio.run.designStepFor
import io.github.clacy44.creative.studio.run.templateChosenFor
import io.github.clacy44.creative.studio.run.templateFor
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * A made design that an earlier version of the studio stored, whose plan no longer compiles to the template that was
 * proved: it is proved again by the proof an imported plan gets, against the campaign and brand it was made for, and
 * its file is written again with the new proof; or it is unreadable, with a sentence that says what to do. Every plan
 * is a recorded one, no provider is called.
 */
@Tag("slow")
class LayoutReproofTest {
    @TempDir
    lateinit var dir: Path

    private val tooSmallProofSizes = 1

    private fun app(): StudioApp = layoutApp(dir, ScriptedGemini { _, _, _ -> error("no provider is called here") })

    private fun fileOf(app: StudioApp, id: String): Path = app.workspace.root.resolve("layouts/$id.json")

    private fun storedLayout(app: StudioApp, id: String): MadeLayout = studioJson.decodeFromString(
        MadeLayout.serializer(),
        Files.readString(fileOf(app, id))
    )

    /** A design imported through the library's own path (proved, saved as a candidate) and accepted. */
    private fun importedAndAccepted(app: StudioApp, plan: String = "good-split-window"): String = runBlocking {
        val id = app.layoutLibrary.import(GOLDEN, ImportLayoutRequest(recordedPlan(plan))).id
        app.layoutLibrary.accept(id)
        id
    }

    /**
     * The file of `id` as an earlier version of the studio could have left it: the digest of the proof is `digest`
     * (none for null), and its numbers are old.
     */
    /**
     * A recorded digest that is not the one of the template the plan compiles to, so that a file that holds it is
     * proved again; a file with no digest at all never is.
     */
    private val wrongDigest = "0".repeat(64)

    private fun makeStale(app: StudioApp, id: String, digest: String? = wrongDigest) {
        val layout = storedLayout(app, id)
        val stale = layout.copy(proof = layout.proof.copy(templateDigest = digest, sizes = tooSmallProofSizes))
        Files.writeString(fileOf(app, id), studioJson.encodeToString(MadeLayout.serializer(), stale))
    }

    /** Counts the proofs the store asks for, which then run as they do. */
    private fun countProofs(store: LayoutStore): AtomicInteger {
        val count = AtomicInteger()
        val real = checkNotNull(store.reprover) { "the library gave the store no way to prove" }
        store.reprover = { layout, accepted -> count.incrementAndGet(); real(layout, accepted) }
        return count
    }

    private fun expectedStale(problem: String) = "the design was made by an earlier version of the studio and no longer passes its checks: $problem. Make it again"

    @Test
    fun `a design whose recorded digest is another one is found, its file holds the new proof, and the next lookups neither prove nor write`() {
        val app = app()
        val id = importedAndAccepted(app)
        val before = storedLayout(app, id)
        makeStale(app, id)
        assertNotEquals(before, storedLayout(app, id))
        val proofs = countProofs(app.layouts)

        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Found, found.javaClass.name + (found as? LayoutLookup.Unreadable)?.problem)
        assertEquals(LayoutStatus.ACCEPTED, found.layout.status)
        assertEquals(1, proofs.get())
        assertEquals(
            before,
            storedLayout(app, id),
            "id, status, provenance, name and plan are as they were, and the proof is the new one"
        )

        val written = Files.getLastModifiedTime(fileOf(app, id))
        val bytes = Files.readAllBytes(fileOf(app, id))
        assertTrue(app.layouts.lookup(id) is LayoutLookup.Found)
        assertTrue(app.layouts.lookup(id) is LayoutLookup.Found)
        assertEquals(1, proofs.get(), "a third lookup does not prove again")
        assertEquals(written, Files.getLastModifiedTime(fileOf(app, id)))
        assertTrue(bytes.contentEquals(Files.readAllBytes(fileOf(app, id))))

        // A store that starts from the file as it is now (a restart) finds it with no proof at all.
        val restarted = LayoutStore(app.workspace)
        restarted.reprover = { _, _ -> error("a design with the right digest is not proved again") }
        assertTrue(restarted.lookup(id) is LayoutLookup.Found)
        assertEquals(written, Files.getLastModifiedTime(fileOf(app, id)))
    }

    @Test
    fun `a design with no recorded digest at all is not proved or written, and is as unreadable as before`() {
        val app = app()
        val id = importedAndAccepted(app)
        makeStale(app, id, digest = null)
        val stored = Files.readAllBytes(fileOf(app, id))
        val proofs = countProofs(app.layouts)
        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Unreadable)
        assertEquals("the layout is not the one that was checked; make or import it again", found.problem)
        assertEquals(0, proofs.get())
        assertTrue(stored.contentEquals(Files.readAllBytes(fileOf(app, id))))
    }

    @Test
    fun `a stored plan changed by hand to one the rules still accept is proved again, and its file holds the digest of the template it now compiles to`() {
        val app = app()
        val id = importedAndAccepted(app)
        val file = fileOf(app, id)
        val original = Files.readString(file)
        val edge = Regex("\"color\"\\s*:\\s*\"accent\"\\s*,\\s*\"opacity\"\\s*:\\s*(100)").find(original) ?: error("no accent panel at opacity 100")
        val changed = original.replaceRange(edge.groups[1]!!.range, "90")
        assertNotEquals(original, changed)
        val plan = studioJson.parseToJsonElement(changed).jsonObject.getValue("plan").toString()
        val now = (acceptPlan(plan, id) as PlanOk).value.template
        assertNotEquals(
            storedLayout(app, id).proof.templateDigest,
            templateDigest(now),
            "the changed plan compiles to another template"
        )
        Files.writeString(file, changed)
        val proofs = countProofs(app.layouts)

        app.templateFor(id, storedLayout(app, id).provenance.brandId)
        assertEquals(1, proofs.get())
        assertEquals(templateDigest(now), storedLayout(app, id).proof.templateDigest)
        assertTrue(app.layouts.lookup(id) is LayoutLookup.Found)
        assertEquals(1, proofs.get(), "it is proved once")
    }

    @Test
    fun `a stored plan that holds a configured key stays unreadable, is entered into the prover and not written, and its sentence does not quote the key`() {
        val app = app()
        val id = importedAndAccepted(app)
        val layout = storedLayout(app, id)
        val withKey = layout.copy(
            plan = JsonObject(layout.plan + ("idea" to JsonPrimitive("Morning light, $FAKE_KEY"))),
            proof = layout.proof.copy(templateDigest = "0".repeat(64), sizes = tooSmallProofSizes)
        )
        Files.writeString(fileOf(app, id), studioJson.encodeToString(MadeLayout.serializer(), withKey))
        assertTrue(Files.readString(fileOf(app, id)).contains(FAKE_KEY))
        val bytes = Files.readAllBytes(fileOf(app, id))
        val proofs = countProofs(app.layouts)

        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Unreadable, found.javaClass.name)
        assertEquals(staleLayoutProblem("its text holds something that looks like a secret key"), found.problem)
        assertFalse(found.problem.contains(FAKE_KEY))
        assertEquals(1, proofs.get(), "the store asked for a proof, and the prover refused before it proved")
        assertTrue(bytes.contentEquals(Files.readAllBytes(fileOf(app, id))), "nothing is written")
    }

    @Test
    fun `a design with the digest of its template is found with no proof and no write`() {
        val app = app()
        val id = importedAndAccepted(app)
        val bytes = Files.readAllBytes(fileOf(app, id))
        val written = Files.getLastModifiedTime(fileOf(app, id))
        val store = LayoutStore(app.workspace)
        store.reprover = { _, _ -> error("a design with the right digest is not proved again") }
        assertTrue(store.lookup(id) is LayoutLookup.Found)
        assertTrue(bytes.contentEquals(Files.readAllBytes(fileOf(app, id))))
        assertEquals(written, Files.getLastModifiedTime(fileOf(app, id)))
    }

    @Test
    fun `every way a made design is used proves a stale one again, and the file then holds the right digest`() {
        val app = app()
        val id = importedAndAccepted(app)
        val right = storedLayout(app, id)
        app.asAi(GOLDEN)
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
        val campaign = app.campaigns.require(GOLDEN)
        val callers = mapOf<String, () -> Unit>(
            "templateFor (preview, rebuild)" to { app.templateFor(id, campaign.brandId) },
            "templateChosenFor (production)" to { app.templateChosenFor(campaign, id) },
            "designStepFor (the production's choice)" to { assertEquals(DesignStep.Keep, app.designStepFor(campaign, DesignChoice.AUTO)) },
            "describeDesign" to { assertEquals(null, app.describeDesign(campaign.brandId, id)!!.problem) },
            "acceptedTemplates (the catalog)" to { assertEquals(listOf(id), app.layoutLibrary.acceptedTemplates(campaign.brandId).map { it.id }) },
            "list" to { assertEquals(null, app.layoutLibrary.list(null, null).single().problem) },
            "campaignDesign" to { assertEquals(null, app.campaignDesign(campaign).current.problem) }
        )
        for ((name, use) in callers) {
            makeStale(app, id)
            use()
            assertEquals(right, storedLayout(app, id), name)
        }
    }

    @Test
    fun `a stored plan edited so that it breaks a rule stays unreadable, with the sentence of an earlier version, and is not proved or written`() {
        val app = app()
        val id = importedAndAccepted(app)
        val original = Files.readString(fileOf(app, id))
        val broken = original.replace(Regex("\"zoom\"\\s*:\\s*100"), "\"zoom\":9999")
        assertNotEquals(original, broken)
        Files.writeString(fileOf(app, id), broken)
        val refusal = acceptPlan(storedLayout(app, id).plan.toString(), id) as PlanRefused
        val proofs = countProofs(app.layouts)

        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Unreadable)
        assertEquals(staleLayoutProblem(refusal.problems.first()), found.problem)
        assertTrue(
            found.problem.startsWith(
                "the design was made by an earlier version of the studio and no longer passes its checks: "
            ),
            found.problem
        )
        assertTrue(found.problem.endsWith(". Make it again"), found.problem)
        assertEquals(0, proofs.get(), "a plan the rules refuse is not proved")
        assertEquals(broken, Files.readString(fileOf(app, id)), "nothing is written")
        val refused = runCatching { app.templateFor(id, "migasol") }.exceptionOrNull() as ApiException
        assertEquals("The made layout \"Split Window\" cannot be read: ${found.problem}.", refused.message)
    }

    @Test
    fun `a design whose proof fails, or whose campaign cannot be proved against now, stays unreadable with the first problem and is not written`() {
        val app = app()
        val id = importedAndAccepted(app)
        makeStale(app, id)
        val bytes = Files.readAllBytes(fileOf(app, id))

        // The campaign's brief is not complete now: its own sentence is the first problem.
        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(campaign.copy(brief = campaign.brief.copy(products = emptyList())))
        val unreadable = app.layouts.lookup(id)
        assertTrue(unreadable is LayoutLookup.Unreadable, unreadable.javaClass.name)
        assertEquals(
            expectedStale("The creative brief is not complete, so no layout can be made yet"),
            unreadable.problem
        )
        assertTrue(bytes.contentEquals(Files.readAllBytes(fileOf(app, id))))

        // A failing proof, as the store is told of it: the first problem, kept while the file stays as it is.
        val store = LayoutStore(app.workspace)
        val asked = AtomicInteger()
        store.reprover = { _, _ -> asked.incrementAndGet(); Reproof.Failed(staleLayoutProblem("Social Square 1080x1080 (square, en, campaign copy): headline: it does not fit")) }
        val failed = store.lookup(id)
        assertTrue(failed is LayoutLookup.Unreadable)
        assertEquals(
            expectedStale("Social Square 1080x1080 (square, en, campaign copy): headline: it does not fit"),
            failed.problem
        )
        store.lookup(id)
        assertEquals(1, asked.get(), "a failure that is the design's is kept while the file is as it is")
        assertTrue(bytes.contentEquals(Files.readAllBytes(fileOf(app, id))))

        // A failure that is not the design's is not kept: the next lookup asks again.
        val transient = LayoutStore(app.workspace)
        val again = AtomicInteger()
        transient.reprover = { _, _ -> again.incrementAndGet(); Reproof.Failed("the design could not be checked again just now; try again in a moment", transient = true) }
        transient.lookup(id)
        transient.lookup(id)
        assertEquals(2, again.get())
    }

    @Test
    fun `a design whose campaign is gone stays unreadable with a sentence that says so, and a design of a brand kit that is gone says that`() {
        val app = app()
        val id = importedAndAccepted(app)
        makeStale(app, id)
        app.campaigns.delete(GOLDEN)
        val gone = app.layouts.lookup(id)
        assertTrue(gone is LayoutLookup.Unreadable)
        assertEquals(expectedStale("the campaign it was made for no longer exists"), gone.problem)
        assertEquals("Split Window", gone.name)
        assertEquals(gone.problem, app.layoutLibrary.list(null, null).single().problem)

        val noKit = "made-nokit001"
        val file = madeLayoutFile(noKit, "accepted", recordedText("good-split-window"), templateDigest = wrongDigest).replace("\"brandId\":\"migasol\"", "\"brandId\":\"no-such-brand\"")
        Files.writeString(fileOf(app, noKit), file)
        val lookup = app.layouts.lookup(noKit)
        assertTrue(lookup is LayoutLookup.Unreadable)
        assertEquals(expectedStale("the campaign it was made for no longer exists"), lookup.problem)

        val unsafe = "made-unsafe01"
        Files.writeString(
            fileOf(app, unsafe),
            madeLayoutFile(unsafe, "accepted", recordedText("good-split-window"), templateDigest = wrongDigest).replace(
                "migasol-golden-mornings",
                ".."
            )
        )
        assertEquals(
            expectedStale("the campaign it was made for no longer exists"),
            (app.layouts.lookup(unsafe) as LayoutLookup.Unreadable).problem
        )
    }

    @Test
    fun `a design of a brand kit that is gone says that, when its campaign is still there`() {
        val app = app()
        val noKit = "made-nokit002"
        Files.createDirectories(fileOf(app, noKit).parent)
        Files.writeString(
            fileOf(app, noKit),
            madeLayoutFile(noKit, "accepted", recordedText("good-split-window"), templateDigest = wrongDigest).replace(
                "\"brandId\":\"migasol\"",
                "\"brandId\":\"no-such-brand\""
            )
        )
        val lookup = app.layouts.lookup(noKit)
        assertTrue(lookup is LayoutLookup.Unreadable)
        assertEquals(expectedStale("the brand kit it was made for no longer exists"), lookup.problem)
    }

    @Test
    fun `a rejected design with another digest is not proved again, and is as unreadable as before`() {
        val app = app()
        val id = importedAndAccepted(app)
        runBlocking { app.layoutLibrary.reject(id) }
        makeStale(app, id)
        val proofs = countProofs(app.layouts)
        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Unreadable)
        assertEquals("the layout is not the one that was checked; make or import it again", found.problem)
        assertEquals(0, proofs.get())
    }

    @Test
    fun `two lookups of one stale design at the same moment prove once and the file is written once`() {
        val app = app()
        val id = importedAndAccepted(app)
        val before = storedLayout(app, id)
        makeStale(app, id)
        val proofs = countProofs(app.layouts)
        val found = runBlocking { (1..6).map { async(Dispatchers.IO) { app.layouts.lookup(id) } }.awaitAll() }
        assertTrue(found.all { it is LayoutLookup.Found })
        assertEquals(1, proofs.get())
        assertEquals(before, storedLayout(app, id))
        val written = Files.getLastModifiedTime(fileOf(app, id))
        runBlocking { (1..6).map { async(Dispatchers.IO) { app.layouts.lookup(id) } }.awaitAll() }
        assertEquals(1, proofs.get())
        assertEquals(written, Files.getLastModifiedTime(fileOf(app, id)))
    }

    @Test
    fun `a file changed while its design was being proved is not written over`() {
        val app = app()
        val id = importedAndAccepted(app)
        makeStale(app, id)
        val store = LayoutStore(app.workspace)
        val real = checkNotNull(app.layouts.reprover)
        var decided = ""
        // A person's decision (the layout is rejected) lands while the old file is being proved.
        store.reprover = { layout, accepted ->
            val proof = real(layout, accepted)
            val current = storedLayout(app, id)
            decided = studioJson.encodeToString(
                MadeLayout.serializer(),
                current.copy(status = LayoutStatus.REJECTED, decidedAt = "2026-12-06T00:00:00Z")
            )
            Files.writeString(fileOf(app, id), decided)
            proof
        }
        assertTrue(store.lookup(id) is LayoutLookup.Found)
        assertEquals(decided, Files.readString(fileOf(app, id)))
        assertEquals(LayoutStatus.REJECTED, storedLayout(app, id).status)
    }
}
