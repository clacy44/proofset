package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.addCustomSize
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.removeCustomSize
import io.github.clacy44.creative.studio.design.layout.storeDesign
import io.github.clacy44.creative.studio.design.layout.storeUsedDesigns
import io.github.clacy44.creative.studio.design.layout.useDesign
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Taking an accepted design of one brand into a campaign of another: the listing (GET .../layouts/reusable) and the
 * taking (POST .../layouts/from/{layoutId}). The campaigns are the seeded Golden Mornings (brand MigaSol) and Summer
 * Refresh (brand Larkwell). No provider is ever called.
 */
@Tag("slow")
class LayoutReuseTest {
    @TempDir
    lateinit var dir: Path

    private val noCalls = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
    private val summer = "summer-refresh"

    private fun app() = layoutApp(dir, noCalls)

    /** Imports the recorded plan [name] into [campaign] and accepts it; returns the id. */
    private suspend fun HttpClient.acceptedDesign(campaign: String, name: String = "good-split-window"): String {
        val imported = postJson("/api/campaigns/$campaign/layouts", "{\"plan\":" + recordedText(name) + "}")
        assertEquals(HttpStatusCode.Created, imported.status, imported.bodyAsText())
        val id = imported.bodyAsText().obj().str("id")
        assertEquals(HttpStatusCode.OK, postJson("/api/layouts/$id/accept", "").status)
        return id
    }

    private suspend fun HttpClient.reusable(campaign: String): List<JsonObject> {
        val response = get("/api/campaigns/$campaign/layouts/reusable")
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        return response.bodyAsText().obj().getValue("items").jsonArray.map { it.jsonObject }
    }

    private suspend fun HttpClient.take(campaign: String, id: String) = postJson(
        "/api/campaigns/$campaign/layouts/from/$id",
        ""
    )

    private fun StudioApp.wroteBy(id: String, provider: String, model: String) {
        val layout = layouts.peek(id)!!
        layouts.write(layout.copy(provenance = layout.provenance.copy(provider = provider, model = model)))
    }

    // The listing.

    @Test
    fun `the listing holds the accepted designs of the other brands only, newest first, each with the brand it was made for and who wrote it, and nothing of the plan`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val older = client.acceptedDesign(GOLDEN)
        delay(20.milliseconds)
        val newer = client.acceptedDesign(GOLDEN, "good-arch-and-sun")
        app.wroteBy(older, "gemini", "gemini-test-model")
        // Not listed: a candidate and a rejected design of the other brand, and the design of the campaign's own brand.
        val candidate = client
            .postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
            .bodyAsText()
            .obj()
            .str("id")
        val rejected = client
            .postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
            .bodyAsText()
            .obj()
            .str("id")
        assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$rejected/reject", "").status)
        val own = client.acceptedDesign(summer)

        val items = client.reusable(summer)
        assertEquals(listOf(newer, older), items.map { it.str("id") }, "newest first, accepted ones of the other brand only")
        assertTrue(candidate !in items.map { it.str("id") } && rejected !in items.map { it.str("id") } && own !in items.map { it.str("id") })
        val brand = app.brands.readBrand("migasol")!!.name
        assertEquals(
            setOf("id", "name", "idea", "brandName", "createdAt"),
            items[0].keys,
            "nothing of the plan, and no writer for a plan that was imported"
        )
        assertEquals(setOf("id", "name", "idea", "brandName", "createdAt", "provider", "model"), items[1].keys)
        assertEquals(brand, items[0].str("brandName"))
        assertEquals("gemini", items[1].str("provider"))
        assertEquals("gemini-test-model", items[1].str("model"))
        assertEquals(app.layouts.peek(newer)!!.provenance.createdAt, items[0].str("createdAt"))
        assertEquals(app.layouts.peek(newer)!!.name, items[0].str("name"))
        assertTrue(items.all { "\"plan\"" !in it.toString() && "\"layouts\"" !in it.toString() })
        // The same brand's own list is the other way round: Larkwell's design is listed for Golden Mornings, and its
        // own accepted ones are not.
        assertEquals(listOf(own), client.reusable(GOLDEN).map { it.str("id") })
        assertEquals(app.brands.readBrand("larkwell")!!.name, client.reusable(GOLDEN).single().str("brandName"))
        assertError(client.get("/api/campaigns/no-such-campaign/layouts/reusable"), HttpStatusCode.NotFound, "not_found")
        assertEquals(0, noCalls.calls.get())
    }

    // The taking.

    @Test
    fun `a design taken into another brand's campaign is a new accepted design of that campaign, proved on its own sizes, whose provenance says where it came from`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = client.acceptedDesign(GOLDEN)
        app.wroteBy(source, "gemini", "gemini-test-model")
        val sourceFile = withContext(Dispatchers.IO) { Files.readAllBytes(app.workspace.resolve("layouts", "$source.json")) }
        val response = client.take(summer, source)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val view = response.bodyAsText().obj()
        val taken = view.str("id")
        assertNotEquals(source, taken)
        assertEquals("accepted", view.str("status"))
        assertEquals("file", view.str("source"))
        assertEquals(summer, view.str("campaignId"))
        assertEquals("gemini", view.str("provider"))
        assertTrue(
            view.getValue("proof").jsonObject.getValue("sizes").jsonPrimitive.content.toInt() > 0,
            "it was proved on the campaign's sizes"
        )
        val stored = app.layouts.peek(taken)!!
        assertEquals("larkwell", stored.provenance.brandId)
        assertEquals(summer, stored.provenance.campaignId)
        assertEquals(source, stored.provenance.fromLayoutId)
        assertEquals(LayoutStatus.ACCEPTED, stored.status)
        assertEquals(app.layouts.peek(source)!!.plan, stored.plan, "the plan is the one that was taken")
        assertTrue(
            withContext(Dispatchers.IO) { Files.readAllBytes(app.workspace.resolve("layouts", "$source.json")) }.contentEquals(sourceFile),
            "the design it was taken from is as it was"
        )
        // It is on the catalog of the campaign's brand, and the campaign may use it.
        val templates = client.get("/api/templates?campaignId=$summer").bodyAsText()
        assertTrue(templates.contains(taken), templates)
        assertFalse(
            client.get("/api/templates?campaignId=$GOLDEN").bodyAsText().contains(taken),
            "and not on the catalog of the brand it was taken from"
        )
        assertEquals(0, noCalls.calls.get(), "no provider was asked")
    }

    @Test
    fun `a stored design that carries a direction is read back and taken as it is, and the same plan posted as an import is refused as an unknown key`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = client.acceptedDesign(GOLDEN)
        val stored = app.layouts.peek(source)!!
        val directed = JsonObject(stored.plan + ("direction" to JsonObject(emptyMap())))
        app.layouts.write(stored.copy(plan = directed))
        assertEquals(directed, app.layouts.peek(source)!!.plan, "the design is read back with its direction")
        assertTrue(app.layouts.lookup(source) is LayoutLookup.Found, "and the lookup, which checks and compiles it, finds it")

        val response = client.take(summer, source)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        assertEquals(directed, app.layouts.peek(response.bodyAsText().obj().str("id"))!!.plan, "the plan was taken as it was")

        val refused = assertError(
            client.postJson("/api/campaigns/$summer/layouts", "{\"plan\":$directed}"),
            HttpStatusCode.UnprocessableEntity,
            "layout_refused"
        )
        val problems = refused.getValue("details").jsonObject.getValue("problems").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Not valid layout data: the top level has the key \"direction\", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners, angle."), problems)
    }

    @Test
    fun `a design that does not fit the campaign's own sizes is refused with the proof's sentences and nothing is stored, and the same design is taken once it fits`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = client.acceptedDesign(GOLDEN, "good-arch-and-sun")
        val before = app.layouts.ids()
        val size = app.addCustomSize(summer, 250, 250)
        val refused = assertError(client.take(summer, source), HttpStatusCode.UnprocessableEntity, "layout_refused")
        assertEquals("This layout was refused.", refused.str("message"))
        val problems = refused.getValue("details").jsonObject.getValue("problems").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(problems.isNotEmpty() && problems.all { it.startsWith("Custom 250 x 250 ") }, problems.toString())
        assertEquals(before, app.layouts.ids(), "nothing was stored")
        app.removeCustomSize(summer, size)
        val taken = client.take(summer, source)
        assertEquals(HttpStatusCode.Created, taken.status, taken.bodyAsText())
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `an id that is not an accepted made design is 404, a malformed id is 400, and a design of the campaign's own brand is 409 with its sentence`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val accepted = client.acceptedDesign(GOLDEN)
        val candidate = client
            .postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
            .bodyAsText()
            .obj()
            .str("id")
        val rejected = client
            .postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
            .bodyAsText()
            .obj()
            .str("id")
        assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$rejected/reject", "").status)
        val before = app.layouts.ids()
        val unknown = assertError(client.take(summer, "made-aaaaaaaa"), HttpStatusCode.NotFound, "not_found").str("message")
        assertEquals("There is no such design.", unknown)
        assertEquals(
            unknown,
            assertError(client.take(summer, candidate), HttpStatusCode.NotFound, "not_found").str("message"),
            "a candidate is not an accepted design"
        )
        assertEquals(
            unknown,
            assertError(client.take(summer, rejected), HttpStatusCode.NotFound, "not_found").str("message"),
            "nor is a rejected one"
        )
        assertError(client.take(summer, "nope"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.take("no-such-campaign", accepted), HttpStatusCode.NotFound, "not_found")
        // The brand's own design, taken into a campaign of the same brand: 409 whatever else is true of it.
        val own = assertError(client.take(GOLDEN, accepted), HttpStatusCode.Conflict, "conflict")
        assertEquals("This design is already available to this brand.", own.str("message"))
        assertEquals(before, app.layouts.ids(), "none of these stored anything")
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `a design whose idea holds the configured key is refused when it is taken, by the key check of an import, and nothing is stored`() {
        // The phrase is in the idea of the recorded plan: a studio that was given it as a key must not read the plan
        // again, whoever wrote it.
        val phrase = "color panel carrying the words"
        var source = ""
        testApplication {
            val first = app()
            application { studioModule(first) }
            source = client.acceptedDesign(GOLDEN)
            assertTrue(first.layouts.peek(source)!!.idea.contains(phrase), "the stored design holds the phrase")
        }
        testApplication {
            val second = layoutApp(dir, noCalls, key = phrase)
            application { studioModule(second) }
            val before = second.layouts.ids()
            val refused = assertError(client.take(summer, source), HttpStatusCode.UnprocessableEntity, "layout_refused")
            assertEquals("This layout was refused.", refused.str("message"))
            val problems = refused.getValue("details").jsonObject.getValue("problems").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(listOf("The text holds something that looks like a secret key, so it was not read."), problems)
            assertFalse(refused.toString().contains(phrase), "the key is not in the answer")
            assertEquals(before, second.layouts.ids(), "nothing was stored")
            assertEquals(0, noCalls.calls.get())
        }
    }

    // A full store.

    @Test
    fun `taking into a full store removes one design that nothing uses and says so, never the design that is being taken, and is refused when nothing else can go`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = client.acceptedDesign(GOLDEN)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 2)
        // Newer than the source: without the source being kept, the source, the oldest unused accepted design, would be
        // the one to go.
        val other = app.storeDesign("Newer Unused", LayoutStatus.ACCEPTED, "2099-01-01T00:00:00Z")
        val holder = app.useDesign(other)
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        val refused = assertError(client.take(summer, source), HttpStatusCode.Conflict, "layout_limit")
        assertEquals(
            "The only made design that could be removed to make room is the one being taken.",
            refused.str("message")
        )
        assertTrue(source in app.layouts.ids() && other in app.layouts.ids())
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)

        app.campaigns.delete(holder)
        val response = client.take(summer, source)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val notes = response.bodyAsText().obj().getValue("proof").jsonObject.getValue("notes").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(
            "The oldest unused made design, Newer Unused, was removed to make room for a new one." in notes,
            notes.toString()
        )
        assertTrue(source in app.layouts.ids(), "the design that was taken is still there")
        assertFalse(other in app.layouts.ids())
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `taking into a full store where truly nothing may go is refused with the sentence that says every design is kept`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = client.acceptedDesign(GOLDEN)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        app.useDesign(source)
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        val refused = assertError(client.take(summer, source), HttpStatusCode.Conflict, "layout_limit")
        assertEquals(
            "200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. " +
                "Choose other layouts for those campaigns, or wait for those jobs to finish.",
            refused.str("message")
        )
        assertEquals(MAX_MADE_LAYOUTS, app.layouts.ids().size)
        assertEquals(0, noCalls.calls.get())
    }
}
