package io.github.clacy44.creative.studio.design.routes

import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PLAN_NESTING_PROBLEM
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.brandLockName
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.CampaignView
import io.github.clacy44.creative.studio.campaign.model.CreateCampaignRequest
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.addCustomSize
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.madeLayoutFile
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.removeCustomSize
import io.github.clacy44.creative.studio.design.library.LAYOUTS_LOCK
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** Layouts that come in as a plan file, and what is done with a layout once it is there. No provider is ever called. */
@Tag("slow")
class LayoutRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val noCalls = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
    private val preview = "/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square&locale=es-MX"

    private fun app() = layoutApp(dir, noCalls)

    private suspend fun HttpClient.import(plan: String, campaign: String = GOLDEN) = postJson(
        "/api/campaigns/$campaign/layouts",
        "{\"plan\":$plan}"
    )

    private suspend fun HttpClient.importGood(name: String = "good-split-window"): JsonObject {
        val response = import(recordedText(name))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.bodyAsText().obj()
    }

    private suspend fun HttpClient.campaign() = studioJson
        .decodeFromString<CampaignView>(getText("/api/campaigns/$GOLDEN"))
        .campaign

    private suspend fun HttpClient.useTemplate(templateId: String): HttpResponse {
        val current = campaign()

        return putJson(
            "/api/campaigns/$GOLDEN",
            studioJson.encodeToString(UpdateCampaignRequest(current.revision, current.copy(templateId = templateId)))
        )
    }

    private fun files(app: StudioApp): List<String> = app.layouts.ids()

    private fun problemsOf(error: JsonObject): List<String> = error
        .getValue("details")
        .jsonObject
        .getValue("problems")
        .jsonArray
        .map { it.jsonPrimitive.content }

    @Test
    fun `a good plan file is proved and saved as a candidate, which can be previewed, accepted, used, rejected and deleted`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val view = client.importGood()
        val id = view.str("id")
        assertTrue(Regex("made-[a-z0-9]{8}").matches(id), id)
        assertEquals(
            setOf("id", "name", "idea", "status", "source", "campaignId", "createdAt", "attempts", "proof"),
            view.keys,
            "no provider or model for a file, no problem for a layout that reads"
        )
        assertEquals("Split Window", view.str("name"))
        assertEquals("candidate", view.str("status"))
        assertEquals("file", view.str("source"))
        assertEquals(GOLDEN, view.str("campaignId"))
        assertEquals(0, view.getValue("attempts").jsonPrimitive.content.toInt())
        assertTrue(view.getValue("proof").jsonObject.getValue("sizes").jsonPrimitive.content.toInt() > 0)
        assertEquals(listOf(id), files(app))
        assertFalse(Files.exists(app.workspace.root.resolve("layouts/answers")), "an imported plan has no answer file")

        // A creative to rebuild with it.
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing").status
        )

        // A candidate is previewed, and nothing else may use it.
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=$id&scale=0.25").status)
        assertEquals(
            "Use this layout first.",
            assertError(
                client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}"),
                HttpStatusCode.Conflict,
                "not_accepted"
            ).str("message")
        )
        assertEquals(
            "There is no template \"$id\".",
            assertError(client.useTemplate(id), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertFalse(client.getText("/api/templates?campaignId=$GOLDEN").contains(id))

        // Accepting makes it a choice: listed with its source, usable by a campaign and by a rebuild.
        assertEquals("accepted", client.postJson("/api/layouts/$id/accept", "").bodyAsText().obj().str("status"))
        assertEquals(
            "accepted",
            client.postJson("/api/layouts/$id/accept", "").bodyAsText().obj().str("status"),
            "accepting twice changes nothing"
        )
        val templates = studioJson
            .parseToJsonElement(client.getText("/api/templates?campaignId=$GOLDEN"))
            .jsonArray
            .map { it.jsonObject }
        assertEquals(builtInTemplateIds + id, templates.map { it.str("id") })
        assertEquals("made", templates.last().str("source"))
        assertEquals("builtIn", templates.first().str("source"))
        assertEquals(HttpStatusCode.OK, client.useTemplate(id).status)
        client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "rebuild")
        val document = client.getJson(SQUARE_ES_PATH).getValue("document").jsonObject
        assertEquals(id, document.getValue("origin").jsonObject.str("templateId"))

        // In use: the campaign names it, and the answer says which.
        val inUse = assertError(client.postJson("/api/layouts/$id/reject", ""), HttpStatusCode.Conflict, "in_use")
        assertEquals("In use by " + client.campaign().name + ". Choose another layout there first.", inUse.str("message"))
        assertEquals(
            listOf(GOLDEN),
            inUse.getValue("details").jsonObject.getValue("campaignIds").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(HttpStatusCode.Conflict, client.delete("/api/layouts/$id").status)
        assertEquals(listOf(id), files(app))

        // Choosing another layout there frees it.
        assertEquals(HttpStatusCode.OK, client.useTemplate("arch").status)
        val rejected = client.postJson("/api/layouts/$id/reject", "")
        assertEquals(HttpStatusCode.OK, rejected.status, rejected.bodyAsText())
        assertEquals("rejected", rejected.bodyAsText().obj().str("status"))
        assertFalse(client.getText("/api/templates?campaignId=$GOLDEN").contains(id))
        assertEquals(
            "There is no template \"$id\".",
            assertError(
                client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )
        assertEquals(
            "That layout was rejected. Make a new one.",
            assertError(client.postJson("/api/layouts/$id/accept", ""), HttpStatusCode.Conflict, "conflict").str(
                "message"
            )
        )
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/layouts/$id").status)
        assertEquals(emptyList(), files(app))
        assertError(client.delete("/api/layouts/$id"), HttpStatusCode.NotFound, "not_found")
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `the list holds the layouts of a campaign and of a status, and an id or a status that is not one is a 400`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val first = client.importGood("good-split-window").str("id")
        val second = client.importGood("good-arch-and-sun").str("id")
        client.postJson("/api/layouts/$second/accept", "")
        fun ids(query: String) = runBlocking { client
            .getJson("/api/layouts$query")
            .getValue("items")
            .jsonArray
            .map { it.jsonObject.str("id") }
            .toSet() }
        assertEquals(setOf(first, second), ids(""))
        assertEquals(setOf(first, second), ids("?campaignId=$GOLDEN"))
        assertEquals(emptySet(), ids("?campaignId=summer-refresh"))
        assertEquals(setOf(first), ids("?status=candidate"))
        assertEquals(setOf(second), ids("?status=accepted&campaignId=$GOLDEN"))
        assertEquals(emptySet(), ids("?status=rejected"))
        assertEquals(
            "The \"status\" parameter must be candidate, accepted or rejected, but is \"done\".",
            assertError(client.get("/api/layouts?status=done"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )

        for (bad in listOf("nonsense", "made-ZZZZZZZZ", "made-1234567"))
            assertError(client.postJson("/api/layouts/$bad/accept", ""), HttpStatusCode.BadRequest, "bad_request")

        assertError(client.postJson("/api/layouts/made-aaaaaaaa/accept", ""), HttpStatusCode.NotFound, "not_found")
        assertError(client.postJson("/api/layouts/made-aaaaaaaa/reject", ""), HttpStatusCode.NotFound, "not_found")
        assertError(
            client.postJson(
                "/api/campaigns/no-such-campaign/layouts",
                "{\"plan\":" + recordedText("good-split-window") + "}"
            ),
            HttpStatusCode.NotFound,
            "not_found"
        )
    }

    @Test
    fun `a plan the checks refuse is a 422 with the sentences, and nothing is stored`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val expected = mapOf(
            "unexpected-key" to "Not valid layout data: the top level has the key \"mood\", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners, angle.",
            "out-of-range" to "tall panel 1 opacity: 5 is too small; use a whole number from 20 to 100",
            "unsafe-name" to "name: has a character that is not allowed; use 3 to 32 letters, digits, spaces, apostrophes, ampersands and hyphens, beginning with a letter or a digit",
            "wrong-shape" to "Not valid layout data: the top level has the key \"layout\", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners, angle.",
            "oversized" to "The answer has 32712 characters; at most 24000 are read."
        )

        for ((name, sentence) in expected) {
            val refused = assertError(
                client.import(recordedText(name)),
                HttpStatusCode.UnprocessableEntity,
                "layout_refused"
            )
            assertEquals("This layout was refused.", refused.str("message"), name)
            assertEquals(listOf(sentence), problemsOf(refused), name)
            assertEquals(emptyList(), files(app), name)
        }

        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `a plan the rules accept but whose layout does not fit one of the campaign's own sizes is a 422 with the proof's sentences, and nothing is stored`() = testApplication {
        val app = app()
        val size = app.addCustomSize(GOLDEN, 250, 250)
        application { studioModule(app) }
        val arch = recordedText("good-arch-and-sun")
        // The rules accept it: only the proof, which builds the campaign's own size too, refuses it.
        assertTrue(acceptPlan(arch, "made-aaaaaaaa") is PlanResult.Ok)
        val refused = assertError(client.import(arch), HttpStatusCode.UnprocessableEntity, "layout_refused")
        assertEquals("This layout was refused.", refused.str("message"))
        val problems = problemsOf(refused)
        assertTrue(problems.isNotEmpty() && problems.all { it.startsWith("Custom 250 x 250 ") }, problems.toString())
        assertTrue(problems.first().contains("cta: the button label needs"), problems.first())
        assertEquals(emptyList(), files(app))
        assertFalse(withContext(Dispatchers.IO) { Files.exists(app.workspace.root.resolve("layouts")) && Files.list(app.workspace.root.resolve("layouts")).use { it.findAny().isPresent } }, "no layout file")

        // The control: a plan that fits that size is stored, and the plan that was refused is stored for the campaign
        // without the size.
        assertEquals(HttpStatusCode.Created, client.import(recordedText("good-split-window")).status)
        app.removeCustomSize(GOLDEN, size)
        assertEquals(HttpStatusCode.Created, client.import(arch).status)
        assertEquals(2, files(app).size)
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `a plan that holds a key is refused without the key in the answer`() = testApplication {
        val key = "ledger-Q7x9-notashape"
        val app = layoutApp(dir, noCalls, key = key)
        application { studioModule(app) }
        val refused = client.import(recordedText("name-is-the-key", key))
        assertEquals(HttpStatusCode.UnprocessableEntity, refused.status)
        val text = refused.bodyAsText()
        assertFalse(text.contains(key), text)
        assertEquals(
            "The text holds something that looks like a secret key, so it was not read.",
            problemsOf(text.obj().getValue("error").jsonObject).single()
        )
        assertEquals(emptyList(), files(app))
    }

    @Test
    fun `a layout whose file was damaged, changed or renamed is refused wherever it is used, and is listed with its problem`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = client.importGood().str("id")
        client.postJson("/api/layouts/$id/accept", "")
        client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing")
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=$id&scale=0.25").status)
        val file = app.workspace.root.resolve("layouts/$id.json")
        val original = withContext(Dispatchers.IO) { Files.readString(file) }
        assertTrue(original.contains("\"zoom\""))
        client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing")

        // Changed by hand to a plan the rules refuse: the cache is not kept past the change.
        withContext(Dispatchers.IO) { Files.writeString(file, original.replace(Regex("\"zoom\"\\s*:\\s*100"), "\"zoom\":9999")) }
        val changed = assertError(client.get("$preview&templateId=$id&scale=0.25"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(
            changed.str("message").startsWith("The made layout \"Split Window\" cannot be read: "),
            changed.str("message")
        )
        val listed = client.getJson("/api/layouts").getValue("items").jsonArray.single().jsonObject
        assertEquals(id, listed.str("id"))
        assertTrue(listed.containsKey("problem"))
        assertFalse(
            client.getText("/api/templates?campaignId=$GOLDEN").contains(id),
            "an unreadable layout is not offered"
        )
        assertError(client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}"), HttpStatusCode.UnprocessableEntity, "invalid")

        // Damaged: not JSON at all.
        withContext(Dispatchers.IO) { Files.writeString(file, "{ this is not json") }
        assertTrue(
            client.getJson("/api/layouts").getValue("items").jsonArray.single().jsonObject.containsKey("problem")
        )
        assertEquals(HttpStatusCode.UnprocessableEntity, client.postJson("/api/layouts/$id/accept", "").status)

        // Put back as it was, it reads again.
        withContext(Dispatchers.IO) { Files.writeString(file, original) }
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=$id&scale=0.25").status)

        // Copied under another id: the file's name must be its own id.
        val other = "made-bbbbbbbb"
        withContext(Dispatchers.IO) { Files.writeString(app.workspace.root.resolve("layouts/$other.json"), original) }
        val copied = client.getJson("/api/layouts").getValue("items").jsonArray.map { it.jsonObject }.first { it.str("id") == other }
        assertTrue(copied.containsKey("problem"), copied.toString())
        assertError(client.get("$preview&templateId=$other"), HttpStatusCode.UnprocessableEntity, "invalid")
    }

    // A file under layouts/ that is damaged, oversized or nested too deep must not be able to make a request fail.

    private val builtIns = builtInTemplateIds

    private fun writeLayoutFile(app: StudioApp, id: String, text: String) {
        Files.createDirectories(app.workspace.root.resolve("layouts"))
        Files.writeString(app.workspace.root.resolve("layouts/$id.json"), text)
    }

    private suspend fun HttpClient.listedLayouts() = getJson("/api/layouts").getValue("items").jsonArray.map { it.jsonObject }

    private suspend fun assertStillServing(client: HttpClient, id: String, problem: String) {
        assertEquals(builtIns, studioJson.parseToJsonElement(client.getText("/api/templates?campaignId=$GOLDEN")).jsonArray.map { it.jsonObject.str("id") }, "the catalog lists the four that ship")
        val listed = client.listedLayouts().single()
        assertEquals(id, listed.str("id"))
        assertEquals(problem, listed.str("problem"))
        assertEquals(HttpStatusCode.OK, client.useTemplate("arch").status, "a campaign is still saved")
    }

    @Test
    fun `a layout file nested 100000 levels deep is listed with its problem, and the catalog, the list and a campaign save still answer`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = "made-deep0001"
        val depth = 100_000
        writeLayoutFile(
            app,
            id,
            madeLayoutFile(id, "accepted", "{\"x\":" + "[".repeat(depth) + "]".repeat(depth) + "}")
        )
        assertStillServing(client, id, "the file is too large to be a layout file")
    }

    @Test
    fun `a layout file under the size limit but nested 30000 levels deep is not decoded, and is listed with its problem`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = "made-deep0002"
        val depth = 30_000
        val text = madeLayoutFile(id, "accepted", "{\"x\":" + "[".repeat(depth) + "]".repeat(depth) + "}")
        assertTrue(text.length < 65_536, "the file is under the size limit, so that the depth is what refuses it: ${text.length}")
        writeLayoutFile(app, id, text)
        assertStillServing(client, id, "the file is not a layout file")
    }

    @Test
    fun `a layout file of 70000 bytes is listed with the too-large problem and its name is not repeated`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = "made-huge0001"
        val empty = madeLayoutFile(id, "accepted", "{}", name = "")
        writeLayoutFile(app, id, madeLayoutFile(id, "accepted", "{}", name = "N".repeat(70_000 - empty.length)))
        assertEquals(70_000L, withContext(Dispatchers.IO) { Files.size(app.workspace.root.resolve("layouts/$id.json")) })
        val response = client.get("/api/layouts")
        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.length < 10_000, "the list is ${body.length} characters")
        assertEquals("the file is too large to be a layout file", client.listedLayouts().single().str("problem"))
        val named = assertError(client.get("$preview&templateId=$id"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(named.str("message").length < 300, named.str("message"))
    }

    @Test
    fun `the list gives a design's path, style and density when its provenance has them and a plain design's view has none of the three`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = client.importGood().str("id")
        val before = client.getText("/api/layouts")
        listOf("path", "style", "density").forEach { assertFalse(before.contains("\"$it\""), "a plain design has no $it") }

        val file = app.workspace.root.resolve("layouts/$id.json")
        val written = withContext(Dispatchers.IO) { Files.readString(file) }.obj()
        val provenance = JsonObject(written.getValue("provenance").jsonObject + mapOf(
            "path" to JsonPrimitive("directed"),
            "style" to JsonPrimitive("geometric"),
            "density" to JsonPrimitive("rich")
        ))
        withContext(Dispatchers.IO) { Files.writeString(file, studioJson.encodeToString(JsonObject(written + ("provenance" to provenance)))) }

        val listed = client.listedLayouts().single()
        assertEquals("directed", listed.str("path"))
        assertEquals("geometric", listed.str("style"))
        assertEquals("rich", listed.str("density"))
    }

    @Test
    fun `the list gives the sentence for a design's card when its provenance has one and a design made without one has no key for it`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = client.importGood().str("id")

        assertFalse(client.getText("/api/layouts").contains("arrangementNote"), "a design with no sentence is listed without the key")

        val sentence = "Split Window has the same arrangement as Other Window at 14 of the 17 sizes: the photograph and the words stand in the same places there."
        val file = app.workspace.root.resolve("layouts/$id.json")
        val written = withContext(Dispatchers.IO) { Files.readString(file) }.obj()
        val provenance = JsonObject(written.getValue("provenance").jsonObject + ("arrangementNote" to JsonPrimitive(sentence)))
        withContext(Dispatchers.IO) { Files.writeString(file, studioJson.encodeToString(JsonObject(written + ("provenance" to provenance)))) }

        assertEquals(sentence, client.listedLayouts().single().str("arrangementNote"))
    }

    @Test
    fun `a layout file whose words are long is listed with them cut short and without control characters`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = "made-long0001"
        writeLayoutFile(app, id, madeLayoutFile(id, "accepted", "{}", name = "Name\\u0007" + "N".repeat(40_000)))
        val listed = client.listedLayouts().single()
        assertEquals("Name" + "N".repeat(28), listed.str("name"))
        assertTrue(listed.str("problem").isNotEmpty())
        assertTrue(client.getText("/api/layouts").length < 3_000)
    }

    @Test
    fun `an import whose plan is nested 500000 levels deep is a 422 with the nesting sentence, and nothing is stored`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val depth = 500_000
        val refused = assertError(
            client.import("{\"x\":" + "[".repeat(depth) + "]".repeat(depth) + "}"),
            HttpStatusCode.UnprocessableEntity,
            "layout_refused"
        )
        assertEquals(listOf(PLAN_NESTING_PROBLEM), problemsOf(refused))
        assertEquals("Not valid layout data: the text is nested more than 16 levels deep.", PLAN_NESTING_PROBLEM)
        assertEquals(emptyList(), app.layouts.ids())
        assertEquals(0, noCalls.calls.get())
    }

    // A stored file is used only while it is the layout that was checked.

    @Test
    fun `with no prover, a hand-written file marked accepted, with no record of what was checked, is not offered, not chosen and not rebuilt with`() = testApplication {
        val app = app()
        application { studioModule(app) }
        // A store that cannot prove a layout again (the library gives it the way to) keeps the guard: what is not the
        // one that was checked is refused.
        app.layouts.reprover = null
        val id = "made-hand0001"
        writeLayoutFile(app, id, madeLayoutFile(id, "accepted", recordedText("good-split-window")))
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing").status
        )
        assertFalse(client.getText("/api/templates?campaignId=$GOLDEN").contains(id), "it is not on the catalog")
        assertEquals(
            "There is no template \"$id\".",
            assertError(client.useTemplate(id), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        val rebuilt = assertError(
            client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}"),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(
            rebuilt.str("message").contains("the layout is not the one that was checked; make or import it again"),
            rebuilt.str("message")
        )
        assertError(client.get("$preview&templateId=$id&scale=0.25"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals(
            "the layout is not the one that was checked; make or import it again",
            client.listedLayouts().single().str("problem")
        )
        assertEquals(HttpStatusCode.OK, client.useTemplate("arch").status)
    }

    @Test
    fun `with no prover, a layout whose recorded digest is not that of the template its plan compiles to is not the one that was checked`() = testApplication {
        val app = app()
        application { studioModule(app) }
        // A store that cannot prove a layout again (the library gives it the way to) keeps the guard: what is not the
        // one that was checked is refused.
        app.layouts.reprover = null
        val id = "made-hand0002"
        writeLayoutFile(
            app,
            id,
            madeLayoutFile(id, "accepted", recordedText("good-split-window"), templateDigest = "0".repeat(64))
        )
        val found = app.layouts.lookup(id)
        assertTrue(found is LayoutLookup.Unreadable, found.javaClass.name)
        assertEquals("the layout is not the one that was checked; make or import it again", found.problem)
        assertEquals("Hand Made", found.name)
    }

    @Test
    fun `with no prover, an imported and accepted layout whose plan was changed by hand to one the rules still accept is refused wherever it is used`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = client.importGood().str("id")
        client.postJson("/api/layouts/$id/accept", "")
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=$id&scale=0.25").status)
        // A store that cannot prove a layout again (the library gives it the way to) keeps the guard: what is not the
        // one that was checked is refused.
        app.layouts.reprover = null
        val file = app.workspace.root.resolve("layouts/$id.json")
        val original = withContext(Dispatchers.IO) { Files.readString(file) }
        assertTrue(original.contains("\"templateDigest\""), "an imported layout keeps the digest of what was proved")
        val edge = Regex("\"color\"\\s*:\\s*\"accent\"\\s*,\\s*\"opacity\"\\s*:\\s*(100)").find(original) ?: error("no accent panel at opacity 100")
        val changed = original.replaceRange(edge.groups[1]!!.range, "90")
        assertNotEquals(original, changed, "one panel's opacity was changed from 100 to 90")
        val plan = studioJson.parseToJsonElement(changed).jsonObject.getValue("plan").toString()
        assertTrue(acceptPlan(plan, id) is PlanResult.Ok, "the rules still accept the changed plan")
        withContext(Dispatchers.IO) { Files.writeString(file, changed) }
        val refused = assertError(client.get("$preview&templateId=$id&scale=0.25"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(
            refused.str("message").contains("the layout is not the one that was checked; make or import it again"),
            refused.str("message")
        )
        assertFalse(client.getText("/api/templates?campaignId=$GOLDEN").contains(id))
        assertEquals(
            "There is no template \"$id\".",
            assertError(client.useTemplate(id), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        withContext(Dispatchers.IO) { Files.writeString(file, original) }
        assertEquals(
            HttpStatusCode.OK,
            client.get("$preview&templateId=$id&scale=0.25").status,
            "put back as it was, it is the layout that was checked"
        )
    }

    @Test
    fun `a plan named with 32 letters and hyphens is not taken for a key`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val plan = recordedText("good-split-window").replace(
            Regex("\"name\"\\s*:\\s*\"[^\"]*\""),
            "\"name\":\"Edge-to-edge-window-over-the-sun\""
        )
        val response = client.import(plan)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        assertEquals("Edge-to-edge-window-over-the-sun", response.bodyAsText().obj().str("name"))
    }

    // A made layout belongs to the brand it was made for: Golden Mornings is MigaSol's, Summer Refresh is Larkwell's.

    private val summer = "summer-refresh"

    private fun idsOf(text: String): List<String> = studioJson.parseToJsonElement(text).jsonArray.map { it.jsonObject.str("id") }

    private suspend fun HttpClient.saveWithTemplate(
        campaignId: String,
        templateId: String
    ): HttpResponse {
        val current = studioJson.decodeFromString<CampaignView>(getText("/api/campaigns/$campaignId")).campaign

        return putJson(
            "/api/campaigns/$campaignId",
            studioJson.encodeToString(UpdateCampaignRequest(current.revision, current.copy(templateId = templateId)))
        )
    }

    @Test
    fun `an accepted layout is on the catalog of a campaign of its brand and of no other, and without a campaign only the standard designs are listed`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        assertEquals(builtIns + id, idsOf(client.getText("/api/templates?campaignId=$GOLDEN")))
        assertEquals(
            builtIns,
            idsOf(client.getText("/api/templates?campaignId=$summer")),
            "a campaign of another brand is not offered it"
        )
        assertEquals(
            builtIns,
            idsOf(client.getText("/api/templates")),
            "with no campaign the answer is the standard designs"
        )
        assertError(client.get("/api/templates?campaignId=no-such-campaign"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/templates?campaignId=Not%20A%20Slug"), HttpStatusCode.BadRequest, "bad_request")

        // A layout made for the other brand's campaign is offered there and not here.
        val theirs = client.import(recordedText("good-arch-and-sun"), summer)
        assertEquals(HttpStatusCode.Created, theirs.status, theirs.bodyAsText())
        val theirId = theirs.bodyAsText().obj().str("id")
        assertEquals(
            builtIns + id,
            idsOf(client.getText("/api/templates?campaignId=$GOLDEN")),
            "a candidate is not offered"
        )
        client.postJson("/api/layouts/$theirId/accept", "")
        assertEquals(builtIns + id, idsOf(client.getText("/api/templates?campaignId=$GOLDEN")))
        assertEquals(builtIns + theirId, idsOf(client.getText("/api/templates?campaignId=$summer")))

        // The list of layouts is per campaign, as it was: the campaign a layout was made for.
        assertEquals(listOf(id), client.getJson("/api/layouts?campaignId=$GOLDEN").getValue("items").jsonArray.map { it.jsonObject.str("id") })
        assertEquals(listOf(theirId), client.getJson("/api/layouts?campaignId=$summer").getValue("items").jsonArray.map { it.jsonObject.str("id") })
    }

    @Test
    fun `a made layout of another brand is no template to a campaign save, a rebuild, a preview or a production, as an id that does not exist is none`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        val candidate = client.importGood("good-arch-and-sun").str("id")
        val nowhere = "made-zzzzzzzz"
        val noTemplate = "There is no template \"%s\"."

        // Saving a campaign of the other brand: the same status, code and sentence as for an id that names nothing.
        val refused = assertError(client.saveWithTemplate(summer, id), HttpStatusCode.BadRequest, "bad_request")
        val unknown = assertError(client.saveWithTemplate(summer, nowhere), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(noTemplate.format(id), refused.str("message"))
        assertEquals(
            unknown.toString().replace(nowhere, id),
            refused.toString(),
            "nothing in the answer says the layout exists"
        )
        assertEquals("diagonal", app.campaigns.require(summer).templateId)
        val other = studioJson.decodeFromString<CampaignView>(client.getText("/api/campaigns/$summer")).campaign
        val create = { template: String ->
            studioJson.encodeToString(
                CreateCampaignRequest(
                    "another-summer",
                    "Another summer",
                    "larkwell",
                    other.brief,
                    templateId = template,
                    formatIds = other.formatIds
                )
            )
        }
        assertEquals(noTemplate.format(id), assertError(client.postJson("/api/campaigns", create(id)), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(noTemplate.format(candidate), assertError(client.postJson("/api/campaigns", create(candidate)), HttpStatusCode.BadRequest, "bad_request").str("message"), "a candidate of another brand is no template, not 'use it first'")

        // A rebuild and a preview that name it.
        val key = "citrus-sparkling-water/social-square/en"
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key), "missing").status)
        val rebuild = "/api/campaigns/$summer/documents/$key/rebuild"
        assertEquals(noTemplate.format(id), assertError(client.postJson(rebuild, "{\"templateId\":\"$id\"}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(noTemplate.format(candidate), assertError(client.postJson(rebuild, "{\"templateId\":\"$candidate\"}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(noTemplate.format(nowhere), assertError(client.postJson(rebuild, "{\"templateId\":\"$nowhere\"}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        val preview = "/api/campaigns/$summer/preview.png?productId=citrus-sparkling-water&formatId=social-square&locale=en"
        assertEquals(
            noTemplate.format(candidate),
            assertError(
                client.get("$preview&templateId=$candidate&scale=0.25"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )

        // A production of a campaign that names it (written past the routes) is refused in the same words, before any
        // job.
        app.campaigns.write(app.campaigns.require(summer).copy(templateId = id))
        assertEquals(
            noTemplate.format(id),
            assertError(
                client.postJson("/api/campaigns/$summer/produce", "{}"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )
        assertEquals(emptyList(), app.jobs.forCampaign(summer))
        app.campaigns.write(app.campaigns.require(summer).copy(templateId = "diagonal"))

        // A campaign of the brand it was made for still chooses it, builds with it and is offered it.
        assertEquals(HttpStatusCode.OK, client.useTemplate(id).status)
        assertEquals(
            HttpStatusCode.Created,
            client.postJson(
                "/api/campaigns",
                studioJson.encodeToString(
                    CreateCampaignRequest(
                        "second-golden",
                        "Second golden",
                        "migasol",
                        client.campaign().brief,
                        templateId = id,
                        formatIds = client.campaign().formatIds
                    )
                )
            ).status
        )
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing").status
        )
        client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "rebuild")
        assertEquals(
            id,
            client
                .getJson(SQUARE_ES_PATH)
                .getValue("document")
                .jsonObject
                .getValue("origin")
                .jsonObject
                .str("templateId")
        )
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}").status)
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `a made layout of another brand, accepted, candidate or rejected, is answered on every route that names a layout in the words and the status of an id that does not exist`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val accepted = acceptedGood(client)
        val candidate = client.importGood("good-arch-and-sun").str("id")
        val rejected = client.importGood("good-edge-to-edge").str("id")
        assertEquals("rejected", client.postJson("/api/layouts/$rejected/reject", "").bodyAsText().obj().str("status"))
        assertEquals(listOf("accepted", "candidate", "rejected"), listOf(accepted, candidate, rejected).map { app.layouts.lookup(it).let { found -> (found as LayoutLookup.Found).layout.status.name.lowercase() } })
        val nowhere = "made-zzzzzzzz"

        val other = studioJson.decodeFromString<CampaignView>(client.getText("/api/campaigns/$summer")).campaign
        val key = "citrus-sparkling-water/social-square/en"
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key), "missing").status)
        val rebuild = "/api/campaigns/$summer/documents/$key/rebuild"
        val preview = "/api/campaigns/$summer/preview.png?productId=citrus-sparkling-water&formatId=social-square&locale=en"

        /** The status and the whole body of what each route answers when the campaign of the other brand names [id]. */
        suspend fun answers(id: String): List<Pair<HttpStatusCode, String>> {
            val save = client.saveWithTemplate(summer, id)
            val create = client.postJson(
                "/api/campaigns",
                studioJson.encodeToString(
                    CreateCampaignRequest(
                        "another-summer",
                        "Another summer",
                        "larkwell",
                        other.brief,
                        templateId = id,
                        formatIds = other.formatIds
                    )
                )
            )
            val rebuilt = client.postJson(rebuild, "{\"templateId\":\"$id\"}")
            val previewed = client.get("$preview&templateId=$id&scale=0.25")
            // A production of a campaign that names it (written past the routes).
            app.campaigns.write(app.campaigns.require(summer).copy(templateId = id))
            val produced = client.postJson("/api/campaigns/$summer/produce", "{}")
            app.campaigns.write(app.campaigns.require(summer).copy(templateId = "diagonal"))
            return listOf(save, create, rebuilt, previewed, produced).map { it.status to it.bodyAsText() }
        }

        val unknown = answers(nowhere)
        assertEquals(List(5) { HttpStatusCode.BadRequest }, unknown.map { it.first })
        assertTrue(
            unknown.all { it.second.contains(nowhere) },
            "the control: every answer names the id it was given, so that the comparison below changes something"
        )

        for (id in listOf(accepted, candidate, rejected)) {
            val refused = answers(id)
            assertEquals(unknown.map { it.first }, refused.map { it.first }, id)
            assertEquals(
                unknown.map { it.second.replace(nowhere, id) },
                refused.map { it.second },
                "$id: the whole body of save, create, rebuild, preview and produce"
            )
        }

        assertEquals(emptyList(), app.jobs.forCampaign(summer))
        assertEquals("diagonal", app.campaigns.require(summer).templateId)
        assertFalse(app.campaigns.exists("another-summer"))
        assertEquals(0, noCalls.calls.get())
    }


    // A made layout is proved on the campaign it was made for, which cannot have the legal line marked required
    // (nothing is made for such a campaign).

    private val legalSentence = "This layout cannot be used while the legal line is marked required. Choose one of the standard designs that come with the studio, or mark the legal line as not required."

    private fun StudioApp.markLegal(campaignId: String, required: Boolean) {
        val c = campaigns.require(campaignId)
        campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = required, legal = it.value.legal ?: "Terms apply.") }))
    }

    @Test
    fun `a campaign whose legal line is marked required cannot name an accepted made layout on a create, a save, a duplicate, a rebuild, a preview or a production, and the catalog still lists it`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing").status
        )
        val before = client.campaign()
        app.markLegal(GOLDEN, true)
        val required = client.campaign()

        // Create and save: the refusal of a template that is no choice, on the field templateId, with the sentence.
        fun assertRefusedAsField(refused: JsonObject, what: String) {
            assertEquals(legalSentence, refused.str("message"), what)
            val issue = refused.getValue("details").jsonObject.getValue("issues").jsonArray.single().jsonObject
            assertEquals("templateId", issue.str("field"), what)
            assertEquals("invalid", issue.str("kind"), what)
        }

        assertRefusedAsField(assertError(client.useTemplate(id), HttpStatusCode.BadRequest, "bad_request"), "save")
        assertEquals(before.templateId, app.campaigns.require(GOLDEN).templateId, "nothing was changed")
        val create = studioJson.encodeToString(
            CreateCampaignRequest(
                "second-golden",
                "Second golden",
                "migasol",
                required.brief,
                templateId = id,
                formatIds = required.formatIds,
                copy = required.copy
            )
        )
        assertRefusedAsField(
            assertError(client.postJson("/api/campaigns", create), HttpStatusCode.BadRequest, "bad_request"),
            "create"
        )
        assertFalse(app.campaigns.exists("second-golden"))

        // A duplicate of a campaign that already names it (written past the routes).
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
        assertRefusedAsField(
            assertError(client.postJson(duplicate, copyBody), HttpStatusCode.BadRequest, "bad_request"),
            "duplicate"
        )
        assertFalse(app.campaigns.exists("golden-copy"))
        // Production: 422 legal_required before any job.
        assertEquals(
            legalSentence,
            assertError(
                client.postJson("/api/campaigns/$GOLDEN/produce", "{}"),
                HttpStatusCode.UnprocessableEntity,
                "legal_required"
            ).str("message")
        )
        assertEquals(emptyList(), app.jobs.forCampaign(GOLDEN))
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = before.templateId))

        // Rebuild and preview that name it.
        assertEquals(
            legalSentence,
            assertError(
                client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}"),
                HttpStatusCode.UnprocessableEntity,
                "legal_required"
            ).str("message")
        )
        assertEquals(
            legalSentence,
            assertError(
                client.get("$preview&templateId=$id&scale=0.25"),
                HttpStatusCode.UnprocessableEntity,
                "legal_required"
            ).str("message")
        )
        assertEquals(
            before.templateId,
            client.getJson(SQUARE_ES_PATH).getValue("document").jsonObject.getValue("origin").jsonObject.str(
                "templateId"
            ),
            "the creative was not changed"
        )

        // The catalog is unchanged: the layout is listed, and a built-in is still a choice, on every one of those
        // routes.
        assertEquals(builtIns + id, idsOf(client.getText("/api/templates?campaignId=$GOLDEN")))
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"orbit\"}").status)
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=fullbleed&scale=0.25").status)
        assertEquals(HttpStatusCode.OK, client.useTemplate("fullbleed").status)

        // The same requests with the line not required are answered as before.
        app.markLegal(GOLDEN, false)
        assertEquals(HttpStatusCode.OK, client.get("$preview&templateId=$id&scale=0.25").status)
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}").status)
        assertEquals(HttpStatusCode.OK, client.useTemplate(id).status)
        assertEquals(HttpStatusCode.Created, client.postJson(duplicate, copyBody).status)
        assertEquals(id, app.campaigns.require("golden-copy").templateId)
        assertEquals(
            HttpStatusCode.Created,
            client.postJson(
                "/api/campaigns",
                studioJson.encodeToString(
                    CreateCampaignRequest(
                        "second-golden",
                        "Second golden",
                        "migasol",
                        required.brief,
                        templateId = id,
                        formatIds = required.formatIds
                    )
                )
            ).status
        )
        app.layoutChoice.templateChosenFor(app.campaigns.require(GOLDEN), id)
        app.markLegal(GOLDEN, true)
        val refusedAgain = assertFailsWith<ApiException> { app.layoutChoice.templateChosenFor(app.campaigns.require(GOLDEN), id) }
        assertEquals("legal_required", refusedAgain.code)
        app.layoutChoice.templateChosenFor(app.campaigns.require(GOLDEN), "arch")
        assertEquals(0, noCalls.calls.get())
    }

    @Test
    fun `a made layout of another brand is still no template, and not a legal_required, for a campaign whose legal line is marked required`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        app.markLegal(summer, true)
        val key = "citrus-sparkling-water/social-square/en"
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key), "missing").status)
        val noTemplate = "There is no template \"$id\"."
        assertEquals(
            noTemplate,
            assertError(
                client.postJson("/api/campaigns/$summer/documents/$key/rebuild", "{\"templateId\":\"$id\"}"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )
        assertEquals(
            noTemplate,
            assertError(client.saveWithTemplate(summer, id), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        app.campaigns.write(app.campaigns.require(summer).copy(templateId = id))
        assertEquals(
            noTemplate,
            assertError(
                client.postJson("/api/campaigns/$summer/produce", "{}"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )
    }

    // A copy of a campaign is a new campaign: it names a made layout only under the same rules as one that is saved.

    private val duplicate = "/api/campaigns/$GOLDEN/duplicate"
    private val copyBody = "{\"id\":\"golden-copy\",\"name\":\"Golden copy\"}"

    @Test
    fun `a duplicate of a campaign that names an accepted made layout of its brand names it too`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        assertEquals(HttpStatusCode.OK, client.useTemplate(id).status)
        val copied = client.postJson(duplicate, copyBody)
        assertEquals(HttpStatusCode.Created, copied.status, copied.bodyAsText())
        assertEquals(id, app.campaigns.require("golden-copy").templateId)
    }

    @Test
    fun `a duplicate of a campaign that names a made layout that is not accepted for its brand is the same 400 as a save, and nothing is written`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val candidate = client.importGood("good-arch-and-sun").str("id")
        val rejected = client.importGood("good-edge-to-edge").str("id")
        client.postJson("/api/layouts/$rejected/reject", "")
        val theirs = client.import(recordedText("good-split-window"), summer).bodyAsText().obj().str("id")
        client.postJson("/api/layouts/$theirs/accept", "")

        for (id in listOf(candidate, rejected, theirs, "made-zzzzzzzz")) {
            // A campaign that names it was written past the routes, as a race with a reject leaves it.
            app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
            val refused = assertError(client.postJson(duplicate, copyBody), HttpStatusCode.BadRequest, "bad_request")
            assertEquals("There is no template \"$id\".", refused.str("message"), id)
            val issue = refused.getValue("details").jsonObject.getValue("issues").jsonArray.single().jsonObject
            assertEquals("templateId", issue.str("field"), id)
            assertEquals("unknown", issue.str("kind"), id)
            assertFalse(app.campaigns.exists("golden-copy"), "nothing was written for $id")
            assertEquals(emptyList(), app.documents.keys("golden-copy"))
        }
    }

    @Test
    fun `a duplicate reads the campaign again under the locks, so that a save made while it waited is what is copied`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val brand = app.workspace.campaignLock(brandLockName(app.campaigns.require(GOLDEN).brandId))
        brand.lock()

        try {
            coroutineScope {
                val copied = async(Dispatchers.Default) { client.postJson(duplicate, copyBody) }
                withContext(Dispatchers.Default) { delay(700.milliseconds) }
                assertFalse(copied.isCompleted, "the duplicate waits for the brand's lock")
                app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = "orbit"))
                brand.unlock()
                assertEquals(HttpStatusCode.Created, copied.await().status)
            }
        } finally {
            if (brand.isLocked)
                brand.unlock()
        }

        assertEquals(
            "orbit",
            app.campaigns.require("golden-copy").templateId,
            "the copy is of the campaign as it is when the locks are held"
        )
    }

    @Test
    fun `a duplicate of a campaign that was deleted and written again for another brand kit while it waited is a 409, and nothing is written`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val source = app.campaigns.require(GOLDEN)
        val brand = app.workspace.campaignLock(brandLockName(source.brandId))
        brand.lock()

        try {
            coroutineScope {
                val copied = async(Dispatchers.Default) { client.postJson(duplicate, copyBody) }
                withContext(Dispatchers.Default) { delay(700.milliseconds) }
                assertFalse(copied.isCompleted, "the duplicate waits for the brand's lock")
                app.campaigns.delete(GOLDEN)
                app.campaigns.write(source.copy(brandId = "larkwell"))
                brand.unlock()
                assertError(copied.await(), HttpStatusCode.Conflict, "conflict")
            }
        } finally {
            if (brand.isLocked)
                brand.unlock()
        }

        assertFalse(app.campaigns.exists("golden-copy"), "nothing was written")
    }

    @Test
    fun `a duplicate of a campaign that names a made layout waits for the layouts lock, and one that names a built-in does not`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        val layouts = app.workspace.campaignLock(LAYOUTS_LOCK)
        layouts.lock()

        try {
            val builtIn = client.postJson(duplicate, "{\"id\":\"golden-plain\",\"name\":\"Plain\"}")
            assertEquals(HttpStatusCode.Created, builtIn.status, "a built-in is not held up by the layouts lock")
            app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = id))
            coroutineScope {
                val copied = async(Dispatchers.Default) { client.postJson(duplicate, copyBody) }
                withContext(Dispatchers.Default) { delay(700.milliseconds) }
                assertFalse(copied.isCompleted, "the duplicate names a made layout and waits for the layouts lock")
                layouts.unlock()
                assertEquals(HttpStatusCode.Created, copied.await().status)
            }
        } finally {
            if (layouts.isLocked)
                layouts.unlock()
        }

        assertEquals(id, app.campaigns.require("golden-copy").templateId)
    }

    // A campaign names a layout, and a layout is rejected, under one order of locks: the campaign's, then the layouts'.

    private suspend fun acceptedGood(client: HttpClient): String {
        val id = client.importGood().str("id")
        client.postJson("/api/layouts/$id/accept", "")
        return id
    }

    @Test
    fun `a campaign save that names a made layout waits for the layouts lock, and one that names a built-in does not`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        val layouts = app.workspace.campaignLock(LAYOUTS_LOCK)
        layouts.lock()

        try {
            assertEquals(HttpStatusCode.OK, client.useTemplate("fullbleed").status, "a built-in is not held up by the layouts lock")
            coroutineScope {
                val put = async(Dispatchers.Default) { client.useTemplate(id) }
                withContext(Dispatchers.Default) { delay(700.milliseconds) }
                assertFalse(put.isCompleted, "the save names a made layout and waits for the layouts lock")
                layouts.unlock()
                assertEquals(HttpStatusCode.OK, put.await().status)
            }
        } finally {
            if (layouts.isLocked)
                layouts.unlock()
        }

        assertEquals(id, client.campaign().templateId)
    }

    @Test
    fun `a rebuild that names a made layout waits for the layouts lock`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/es-MX"), "missing").status
        )
        val layouts = app.workspace.campaignLock(LAYOUTS_LOCK)
        layouts.lock()

        try {
            coroutineScope {
                val rebuild = async(Dispatchers.Default) { client.postJson("$SQUARE_ES_PATH/rebuild", "{\"templateId\":\"$id\"}") }
                withContext(Dispatchers.Default) { delay(700.milliseconds) }
                assertFalse(rebuild.isCompleted, "the rebuild names a made layout and waits for the layouts lock")
                layouts.unlock()
                assertEquals(HttpStatusCode.OK, rebuild.await().status)
            }
        } finally {
            if (layouts.isLocked)
                layouts.unlock()
        }
    }

    @Test
    fun `a layout that a campaign save and a reject race for is never both chosen and rejected`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = acceptedGood(client)
        val accepted = (app.layouts.lookup(id) as LayoutLookup.Found).layout
        var chosen = 0
        var rejected = 0
        repeat(30) { round ->
            app.layouts.write(accepted)
            assertEquals(HttpStatusCode.OK, client.useTemplate("arch").status)
            val results = withContext(Dispatchers.Default) {
                listOf(
                    async { client.useTemplate(id).status == HttpStatusCode.OK },
                    async {
                        delay((round % 4).milliseconds)

                        try {
                            app.layoutLibrary.reject(id)
                            true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            false
                        }
                    }
                ).awaitAll()
            }
            val (put, reject) = results
            assertFalse(put && reject, "round $round: the campaign names the layout and the layout was rejected")
            val now = (app.layouts.lookup(id) as LayoutLookup.Found).layout.status

            if (put)
                assertEquals(LayoutStatus.ACCEPTED, now, "round $round: a campaign names it, so it stays accepted")

            if (reject)
                assertEquals("arch", client.campaign().templateId, "round $round")

            if (put)
                chosen++

            if (reject)
                rejected++
        }
        assertEquals(30, chosen + rejected, "every round ends with exactly one of the two")
    }

    @Test
    fun `the list leaves out a layout whose file is gone since the ids were read`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val id = client.importGood().str("id")
        val listed = app.layoutLibrary.list(listOf(id, "made-zzzzzzzz"), null, null)
        assertEquals(listOf(id), listed.map { it.id })
        assertEquals(listOf(id), client.listedLayouts().map { it.str("id") })
    }
}
