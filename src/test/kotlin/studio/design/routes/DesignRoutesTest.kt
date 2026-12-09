package io.github.clacy44.creative.studio.design.routes

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.conceptAnswers
import io.github.clacy44.creative.studio.design.designApp
import io.github.clacy44.creative.studio.design.layout.madeLayoutFile
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.with
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Who designs a campaign: its mode and direction, the two routes that describe a design, and what a campaign file
 * without them means. No provider is called.
 */
@Tag("slow")
class DesignRoutesTest {
    @TempDir
    lateinit var dir: Path

    /**
     * Each candidate is answered with the recorded plan that keeps to its concept (its family and the ground of its
     * words); an answer that leaves them is refused at the concept stage.
     */
    private val answers = conceptAnswers()
    private val archName = builtInTemplate("arch")!!.name

    private fun app(key: String? = FAKE_KEY, folder: String = "workspace") = designApp(
        dir,
        answers,
        key = key,
        folder = folder
    )

    private suspend fun HttpClient.campaignOf(id: String): JsonObject = getJson("/api/campaigns/$id")
        .getValue("campaign")
        .jsonObject

    private suspend fun HttpClient.create(id: String, extra: String = "") = postJson(
        "/api/campaigns",
        campaignJson(id, "larkwell", extra = extra)
    )

    private suspend fun HttpClient.save(id: String, change: (JsonObject) -> JsonObject): HttpResponse {
        val view = getJson("/api/campaigns/$id")
        val campaign = view.getValue("campaign").jsonObject
        val body = buildJsonObject { put("baseRevision", campaign.getValue("revision")); put("campaign", change(campaign)) }
        return putJson("/api/campaigns/$id", body.toString())
    }

    private suspend fun HttpClient.design(id: String = GOLDEN): JsonObject = getJson("/api/campaigns/$id/design")

    private fun writeLayoutFile(app: StudioApp, id: String, text: String) {
        Files.createDirectories(app.workspace.root.resolve("layouts"))
        Files.writeString(app.workspace.root.resolve("layouts/$id.json"), text)
    }

    // The campaign's fields.

    @Test
    fun `a campaign made without a mode is a standard one, one made with ai says so, and the direction is stored trimmed`() = testApplication {
        val app = app()
        application { studioModule(app) }
        assertEquals(HttpStatusCode.Created, client.create("plain-one").status)
        val plain = client.campaignOf("plain-one")
        assertEquals("standard", plain.str("designMode"), "the mode is always sent")
        assertFalse(plain.containsKey("designDirection"))
        assertEquals(
            HttpStatusCode.Created,
            client.create("model-one", ",'designMode':'ai','designDirection':'  warm and calm  '").status
        )
        val model = client.campaignOf("model-one")
        assertEquals("ai", model.str("designMode"))
        assertEquals("warm and calm", model.str("designDirection"))
        assertEquals(
            HttpStatusCode.Created,
            client.create("blank-one", ",'designMode':'ai','designDirection':'   '").status
        )
        assertFalse(client.campaignOf("blank-one").containsKey("designDirection"), "a blank direction is none")
        assertEquals(
            "ai",
            app.campaigns.require("model-one").designMode.let { studioJson
                .encodeToString(DesignMode.serializer(), it)
                .trim('"') }
        )
        assertError(client.create("odd-one", ",'designMode':'robot'"), HttpStatusCode.BadRequest, "bad_request")
        val file = withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/model-one/campaign.json")) }
        assertTrue("\"designMode\": \"ai\"" in file && "\"designDirection\": \"warm and calm\"" in file, file)
    }

    @Test
    fun `a campaign file with no mode reads as a standard one, whichever of the studio's campaigns it is`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val path = app.workspace.root.resolve("campaigns/$GOLDEN/campaign.json")
        val stored = studioJson.parseToJsonElement(withContext(Dispatchers.IO) { Files.readString(path) }).jsonObject
        assertEquals("standard", stored.str("designMode"))
        withContext(Dispatchers.IO) {
            Files.writeString(
                path,
                studioJson.encodeToString(JsonObject.serializer(), JsonObject(stored - "designMode" - "designDirection"))
            )
        }
        assertEquals(DesignMode.STANDARD, app.campaigns.require(GOLDEN).designMode)
        assertEquals("standard", client.campaignOf(GOLDEN).str("designMode"))
        assertEquals("standard", client.design().str("mode"))
    }

    @Test
    fun `a direction of more than 200 characters, of two lines, or that holds a key is refused on the field, and nothing is stored`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val long = client.create("long-one", ",'designMode':'ai','designDirection':'" + "x".repeat(201) + "'")
        val tooLong = assertError(long, HttpStatusCode.BadRequest, "bad_request")
        val issue = tooLong.getValue("details").jsonObject.getValue("issues").jsonArray.single().jsonObject
        assertEquals("designDirection", issue.str("field"))
        assertEquals("tooLong", issue.str("kind"))
        assertEquals("200", issue.getValue("limit").jsonPrimitive.content)
        assertEquals("201", issue.getValue("actual").jsonPrimitive.content)
        assertEquals("The design direction must be at most 200 characters, but has 201.", tooLong.str("message"))
        val lines = assertError(
            client.create("lines-one", ",'designDirection':'one\\ntwo'"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals("The design direction must be one line of plain text.", lines.str("message"))
        assertEquals(
            "invalid",
            lines.getValue("details").jsonObject.getValue("issues").jsonArray.single().jsonObject.str("kind")
        )
        val shaped = assertError(
            client.create("shaped-one", ",'designDirection':'use AIzaSy0123456789abcdef'"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals("The design direction holds something that looks like a secret key.", shaped.str("message"))
        assertEquals(
            "designDirection",
            shaped.getValue("details").jsonObject.getValue("issues").jsonArray.single().jsonObject.str("field")
        )
        val configured = assertError(
            client.create("keyed-one", ",'designDirection':'say $FAKE_KEY'"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals("The design direction holds something that looks like a secret key.", configured.str("message"))
        assertEquals(setOf("summer-refresh", GOLDEN), app.campaigns.ids().toSet(), "no campaign was stored")
        assertFalse(
            app.workspace.root.toFile().walkTopDown().any { it.isFile && it.readText().contains(FAKE_KEY) },
            "the key is in no file"
        )
        // The same rules on a save.
        val saved = client.save(GOLDEN) { it.with("designDirection" to JsonPrimitive("x".repeat(201))) }
        assertError(saved, HttpStatusCode.BadRequest, "bad_request")
        assertEquals(null, app.campaigns.require(GOLDEN).designDirection)
    }

    @Test
    fun `a save keeps the mode and the direction, trimmed, and choosing a standard design takes the campaign back to a standard one`() = testApplication {
        val app = app()
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.save(GOLDEN) { it.with("designMode" to JsonPrimitive("ai"), "designDirection" to JsonPrimitive("  bold  ")) }.status)
        assertEquals("ai", client.campaignOf(GOLDEN).str("designMode"))
        assertEquals("bold", client.campaignOf(GOLDEN).str("designDirection"))
        // The same template again, with a new direction: the mode is the body's.
        assertEquals(
            HttpStatusCode.OK,
            client.save(GOLDEN) { it.with("designDirection" to JsonPrimitive("bolder")) }.status
        )
        assertEquals("ai", client.campaignOf(GOLDEN).str("designMode"))
        // Another standard design chosen, with the body still saying ai: the choice wins.
        assertEquals(
            HttpStatusCode.OK,
            client
                .save(GOLDEN) { it.with("templateId" to JsonPrimitive("orbit"), "designMode" to JsonPrimitive("ai")) }
                .status
        )
        val after = client.campaignOf(GOLDEN)
        assertEquals("orbit", after.str("templateId"))
        assertEquals("standard", after.str("designMode"))
        assertEquals("bolder", after.str("designDirection"), "the direction is kept for a later switch back")
        // And back to the model's design: only the mode is the body's to change.
        assertEquals(HttpStatusCode.OK, client.save(GOLDEN) { it.with("designMode" to JsonPrimitive("ai")) }.status)
        assertEquals("ai", client.campaignOf(GOLDEN).str("designMode"))
    }

    @Test
    fun `a copy of a campaign has its mode and direction`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.asAi(GOLDEN, "quiet")
        assertEquals(
            HttpStatusCode.Created,
            client
                .postJson("/api/campaigns/$GOLDEN/duplicate", "{\"id\":\"golden-copy\",\"name\":\"Golden copy\"}")
                .status
        )
        val copy = client.campaignOf("golden-copy")
        assertEquals("ai", copy.str("designMode"))
        assertEquals("quiet", copy.str("designDirection"))
    }

    // GET design.

    @Test
    fun `a campaign that uses a standard design is described as one, with its design and what the next production does`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val view = client.design()
        assertEquals(
            setOf("campaignId", "mode", "writerAvailable", "writerModel", "legalRequired", "next", "current"),
            view.keys
        )
        assertEquals("standard", view.str("mode"))
        assertEquals("standard", view.str("next"))
        assertEquals("true", view.getValue("writerAvailable").toString())
        assertEquals("false", view.getValue("legalRequired").toString())
        val current = view.getValue("current").jsonObject
        assertEquals(setOf("templateId", "source", "name", "idea"), current.keys)
        assertEquals("arch", current.str("templateId"))
        assertEquals("standard", current.str("source"))
        assertEquals(archName, current.str("name"))
        assertEquals(HttpStatusCode.NotFound, client.get("/api/campaigns/no-such-campaign/design").status)
    }

    @Test
    fun `the next production of a campaign the model designs is a design, a fallback with its reason, or a kept design`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.asAi(GOLDEN, "airy")
        val ask = client.design()
        assertEquals("ai", ask.str("mode"))
        assertEquals("airy", ask.str("direction"))
        assertEquals("design", ask.str("next"))
        assertFalse(ask.containsKey("nextReason"))
        assertEquals(
            setOf(
                "campaignId",
                "mode",
                "direction",
                "writerAvailable",
                "writerModel",
                "legalRequired",
                "next",
                "current"
            ),
            ask.keys
        )

        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = true) }))
        val legal = client.design()
        assertEquals("fallback", legal.str("next"))
        assertEquals("legalRequired", legal.str("nextReason"))
        assertEquals("true", legal.getValue("legalRequired").toString())
        app.campaigns.write(c)

    }

    @Test
    fun `without a Gemini key the next production is a fallback that says why, and the provider's own note is given`() = testApplication {
        val app = app(key = null)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val note = client.design()
        assertEquals("fallback", note.str("next"))
        assertEquals("unavailable", note.str("nextReason"))
        assertEquals("false", note.getValue("writerAvailable").toString())
        assertEquals(
            "Not available: set GEMINI_API_KEY in the .env file and restart the studio.",
            note.str("unavailableNote")
        )
        assertFalse(note.containsKey("writerModel"))
    }

    @Test
    fun `a design the model made is described with who wrote it and the standard design its wide sizes follow, and the production that made it is the last one`() = testApplication {
        val app = app()
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val made = job.result!!.getValue("design").jsonObject.str("templateId")
        val view = client.design()
        assertEquals("keep", view.str("next"))
        val current = view.getValue("current").jsonObject
        assertEquals(made, current.str("templateId"))
        assertEquals("model", current.str("source"))
        assertEquals("accepted", current.str("status"))
        assertEquals("gemini", current.str("provider"))
        assertEquals(job.id, current.str("jobId"))
        assertTrue(current.str("model").isNotEmpty() && current.str("createdAt").isNotEmpty() && current.str("idea").isNotEmpty())
        val family = current.str("family")
        assertEquals(builtInTemplate(family)!!.name, current.str("familyName"))
        val last = view.getValue("lastProduction").jsonObject
        assertEquals(job.id, last.str("jobId"))
        assertTrue(last.containsKey("finishedAt"))
        val block = last.getValue("design").jsonObject
        assertEquals("made", block.str("outcome"))
        assertEquals(made, block.str("templateId"))
        // A later production that keeps it is the newest, and a standard production has no block to show.
        val kept = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(kept.id, client.design().getValue("lastProduction").jsonObject.str("jobId"))
        assertEquals(
            "kept",
            client.design().getValue("lastProduction").jsonObject.getValue("design").jsonObject.str("outcome")
        )
        // The catalog says the same of it, and says nothing new of a standard design.
        val templates = studioJson
            .parseToJsonElement(client.getText("/api/templates?campaignId=$GOLDEN"))
            .jsonArray
            .map { it.jsonObject }
        val entry = templates.single { it.str("id") == made }
        assertEquals("made", entry.str("source"))
        assertEquals("gemini", entry.str("provider"))
        assertEquals(family, entry.str("family"))
        assertEquals(builtInTemplate(family)!!.name, entry.str("familyName"))
        assertTrue(entry.containsKey("model"))
        for (standard in templates.filter { it.str("id") != made }) {
            assertTrue(
                standard.keys.none { it in setOf("provider", "model", "family", "familyName") },
                standard.toString()
            )
        }
    }

    @Test
    fun `a design that cannot be read is described with its problem, and one that is not there says so`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = app.layouts.newId()
        writeLayoutFile(
            app,
            id,
            madeLayoutFile(
                id,
                "accepted",
                recordedText("good-split-window"),
                name = "Hand Made",
                templateDigest = "0".repeat(64)
            ).replace("migasol-golden-mornings", "gone-campaign")
        )
        app.asAi(GOLDEN)
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
        val unreadable = client.design().getValue("current").jsonObject
        assertEquals(id, unreadable.str("templateId"))
        assertEquals("Hand Made", unreadable.str("name"))
        assertEquals(staleLayoutProblem("the campaign it was made for no longer exists"), unreadable.str("problem"))
        assertEquals("design", client.design().str("next"), "a design that cannot be used is asked for again")
        withContext(Dispatchers.IO) { Files.delete(app.workspace.root.resolve("layouts/$id.json")) }
        val missing = client.design().getValue("current").jsonObject
        assertEquals("missing", missing.str("source"))
        assertEquals("A design", missing.str("name"))
        assertEquals("", missing.str("idea"))
        assertEquals("There is no such design.", missing.str("problem"))
    }

    // GET designs/{id}.

    @Test
    fun `a design is described for its own brand only, a standard one or a candidate, and another brand's is not there`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val imported = client
            .postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
            .bodyAsText()
            .obj()
            .str("id")
        val own = client.getJson("/api/campaigns/$GOLDEN/designs/$imported")
        assertEquals("candidate", own.str("status"))
        assertEquals("file", own.str("source"))
        assertFalse(own.containsKey("provider"))
        assertEquals(
            setOf("templateId", "source", "name", "idea", "status", "createdAt", "family", "familyName"),
            own.keys
        )
        val standard = client.getJson("/api/campaigns/$GOLDEN/designs/orbit")
        assertEquals("standard", standard.str("source"))
        assertEquals(builtInTemplate("orbit")!!.name, standard.str("name"))
        assertEquals(setOf("templateId", "source", "name", "idea"), standard.keys)
        // The other brand's campaign does not see it, and says what it says of a design that does not exist.
        val elsewhere = assertError(
            client.get("/api/campaigns/summer-refresh/designs/$imported"),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertEquals("There is no such design.", elsewhere.str("message"))
        assertEquals(
            elsewhere.str("message"),
            assertError(
                client.get("/api/campaigns/summer-refresh/designs/made-zzzzzzzz"),
                HttpStatusCode.NotFound,
                "not_found"
            ).str("message")
        )
        assertError(client.get("/api/campaigns/$GOLDEN/designs/no-such-design"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/campaigns/$GOLDEN/designs/Not%20Valid"), HttpStatusCode.BadRequest, "bad_request")
    }
}
