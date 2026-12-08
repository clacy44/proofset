package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.layerOrNull
import io.github.clacy44.creative.studio.layers
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.num
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.resetOf
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.strings
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withLayers
import io.github.clacy44.creative.studio.withNumber
import io.github.clacy44.creative.studio.withText
import io.github.clacy44.creative.studio.model.Approval
import io.github.clacy44.creative.studio.model.ReviewResult
import io.github.clacy44.creative.studio.store.DocKey
import io.github.clacy44.creative.pipeline.check.Status
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class DocumentRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun shape(id: String, x: Double, y: Double, w: Double, h: Double): JsonObject = buildJsonObject {
        put("type", "shape"); put("id", id); put("name", id)
        put("x", x); put("y", y); put("width", w); put("height", h)
        put("shape", "rect")
        put("fill", buildJsonObject { put("type", "solid"); put("color", "#FF0000") })
    }

    private fun group(id: String): JsonObject = buildJsonObject {
        put("type", "group"); put("id", id); put("name", id); put("x", 0.0); put("y", 0.0); put("width", 1.0); put(
            "height",
            1.0
        )
    }

    @Test
    fun `the matrix lists every expected creative, built or not`() = testApplication {
        application { studioModule(realApp(dir)) }
        val before = client.getJson("/api/campaigns/$GOLDEN/matrix")
        val products = before.getValue("products").jsonArray.size
        val formats = before.getValue("formats").jsonArray.size
        val locales = before.strings("locales")
        assertEquals(listOf("en", "es-MX"), locales)
        assertEquals(2, products)
        assertEquals(products * formats * locales.size, before.getValue("cells").jsonArray.size)
        assertTrue(
            before.getValue("cells").jsonArray.none { it.jsonObject.getValue("exists").jsonPrimitive.content == "true" }
        )

        client.builtSquare()
        val after = client.getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray.map { it.jsonObject }
        val cell = after.first { it.str("key") == SQUARE_ES }
        assertEquals("true", cell.getValue("exists").jsonPrimitive.content)
        assertEquals(1L, cell.long("revision"))
        assertEquals("hot-cake-mix", cell.str("productId"))
        assertEquals(1, after.count { it.getValue("exists").jsonPrimitive.content == "true" })
        assertEquals(404, client.get("/api/campaigns/nope/matrix").status.value)
    }

    @Test
    fun `building the whole matrix makes a document for every key and a rebuild changes nothing that was not changed`() = testApplication {
        application { studioModule(realApp(dir)) }
        val first = client.build(GOLDEN, null).bodyAsText().obj()
        val cells = client.getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray
        assertEquals(cells.size, first.getValue("built").jsonArray.size + first.getValue("failed").jsonArray.size)
        // The layout engine's own failures (a button label that does not fit a skyscraper column) are reported, never
        // swallowed: each one is on its cell, and its creative simply has no document.
        val failed = first.getValue("failed").jsonArray.map { it.jsonObject }
        assertTrue(failed.size < cells.size / 4, "only a few creatives fail to lay out, but ${failed.size} did")
        val matrix = client.getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray.map { it.jsonObject }
        assertEquals(failed.size, matrix.count { it["failure"] != null })
        assertTrue(failed.all { f -> matrix.first { it.str("key") == "${f.str("productId")}/${f.str("formatId")}/${f.str("locale")}" }.getValue("exists").jsonPrimitive.content == "false" })
        val again = client.build(GOLDEN, null).bodyAsText().obj()
        assertEquals(0, again.getValue("built").jsonArray.size, "a second build of missing documents builds none")
        assertEquals(
            failed.size,
            again.getValue("failed").jsonArray.size,
            "the creatives that did not fit are tried again"
        )
        val rebuilt = client.build(GOLDEN, null, "rebuild").bodyAsText().obj()
        assertEquals(first.getValue("built").jsonArray.size, rebuilt.getValue("built").jsonArray.size)
        // Nothing differed, so no revision moved and no approval can have gone stale.
        assertTrue(
            client
                .getJson("/api/campaigns/$GOLDEN/matrix")
                .getValue("cells")
                .jsonArray
                .mapNotNull { it.jsonObject["revision"] }
                .all { it.jsonPrimitive.content == "1" }
        )
    }

    @Test
    fun `build refuses keys outside the campaign and an incomplete brief`() = testApplication {
        application { studioModule(realApp(dir)) }
        // A locale the campaign does not have is a 404 (S4); a product or format that is not part of it stays a 400.
        assertError(
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/fr-FR")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.build(GOLDEN, listOf("hot-cake-mix/no-such-format/es-MX")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.build(GOLDEN, listOf("../../x/y")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.build(GOLDEN, listOf("not-a-key")), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.postJson("/api/campaigns/$GOLDEN/documents/build", """{"mode":"sometimes"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        val draft = """{"id":"draft-one","name":"Draft","brandId":"migasol","brief":{"market":{"region":"Mexico","locale":"es-MX"},
            "audience":"Adults","message":"Hello","translations":{"es-MX":"Hola"},
            "products":[{"id":"only","name":"Only","description":"One product is not enough"}]}}"""
        assertEquals(HttpStatusCode.Created, client.postJson("/api/campaigns", draft).status)
        val error = assertError(client.build("draft-one", null), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(error.getValue("details").jsonObject.getValue("problems").jsonArray.isNotEmpty())
        assertFalse(dir.resolve("workspace/campaigns/draft-one/documents").toFile().exists())
    }

    @Test
    fun `a document is read with the renderer's metrics for every layer`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        assertEquals(SQUARE_ES, view.str("key"))
        val metrics = view.getValue("metrics").jsonObject
        assertEquals(view.document().layers().map { it.str("id") }, metrics.keys.toList())
        assertEquals(app.brands.readMeta("migasol")!!.revision, view.long("brandRevision"))
        assertEquals("Dale un toque dorado a tus mañanas", view.document().layer("headline").str("text"))
        assertNotNull(
            metrics.getValue("headline").jsonObject["text"],
            "a text layer's metrics carry the text measurements"
        )
        assertError(
            client.get("/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/en"),
            HttpStatusCode.NotFound,
            "not_found"
        )
    }

    @Test
    fun `a stale PUT answers 409 revision_conflict with the current revision`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val moved = view.document().changingLayer("headline") { it.withNumber("x", it.num("x") + 5) }
        assertEquals(HttpStatusCode.OK, client.save(SQUARE_ES_PATH, view, moved).status)
        // The same baseRevision again: another tab saved first.
        val error = assertError(client.save(SQUARE_ES_PATH, view, moved), HttpStatusCode.Conflict, "revision_conflict")
        assertEquals(2L, error.getValue("details").jsonObject.long("currentRevision"))
    }

    @Test
    fun `an override is recorded by the server from a plain PUT, and reset clears it`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val original = view.document().layer("headline")
        assertEquals(emptyList(), original.strings("overrides"))

        // A plain PUT: the client moved the headline and said nothing about overrides.
        val moved = view.document().changingLayer("headline") { it.withNumber("x", it.num("x") + 12) }
        val saved = client.save(SQUARE_ES_PATH, view, moved)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        val after = saved.bodyAsText().obj()
        assertEquals(2L, after.document().long("revision"))
        assertEquals(listOf("x"), after.document().layer("headline").strings("overrides"))
        assertEquals(original.num("x") + 12, after.document().layer("headline").num("x"))

        // Editing the linked text detaches it from the campaign copy.
        val edited = after.document().changingLayer("headline") { it.withText("text", "Mi propio titular") }
        val detached = client.save(SQUARE_ES_PATH, after, edited).bodyAsText().obj()
        assertEquals(listOf("text", "x"), detached.document().layer("headline").strings("overrides").sorted())

        // Reset: the text goes back to the campaign's words and leaves the overrides; the position stays.
        val reset = client.save(SQUARE_ES_PATH, detached, reset = resetOf("headline", "text"))
        assertEquals(HttpStatusCode.OK, reset.status, reset.bodyAsText())
        val back = reset.bodyAsText().obj().document().layer("headline")
        assertEquals(listOf("x"), back.strings("overrides"))
        assertEquals("Dale un toque dorado a tus mañanas", back.str("text"))
        assertEquals(original.num("x") + 12, back.num("x"))
    }

    @Test
    fun `deleting a template layer is recorded as a removed slot and a rebuild can restore it`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val without = view.document().withLayers(view.document().layers().filter { it.str("id") != "subheadline" })
        val saved = client.save(SQUARE_ES_PATH, view, without).bodyAsText().obj()
        assertEquals(listOf("subheadline"), saved.document().strings("removedSlots"))
        assertNull(saved.document().layerOrNull("subheadline"))
        // A plain rebuild does not bring it back.
        val rebuilt = client.postJson("$SQUARE_ES_PATH/rebuild", "").bodyAsText().obj()
        assertNull(rebuilt.document().layerOrNull("subheadline"))
        val restored = client
            .postJson("$SQUARE_ES_PATH/rebuild", """{"restoreSlots":["subheadline"]}""")
            .bodyAsText()
            .obj()
        assertNotNull(restored.document().layerOrNull("subheadline"))
        assertEquals(emptyList(), restored.document().strings("removedSlots"))
    }

    @Test
    fun `a creative lists the slots it does not show, with why, and a restore says what it did for each slot it was asked for`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        assertEquals(emptyList(), view.getValue("notShown").jsonArray.toList(), "everything is shown on the square")
        assertNull(view["restored"], "an answer that restored nothing has no restored")
        // A deleted layer: deleted, with no sentence.
        val without = view.document().withLayers(view.document().layers().filter { it.str("id") != "subheadline" })
        val saved = client.save(SQUARE_ES_PATH, view, without).bodyAsText().obj()
        val deleted = saved.getValue("notShown").jsonArray.map { it.jsonObject }.single()
        assertEquals("subheadline" to "deleted", deleted.str("slot") to deleted.str("kind"))
        assertFalse("reason" in deleted)
        assertNull(saved["restored"], "a save has no restored")
        val read = client.getJson(SQUARE_ES_PATH)
        assertEquals(saved.getValue("notShown"), read.getValue("notShown"), "and a read says the same")
        assertNull(read["restored"])
        // Restoring brings it back, and the restore says it is shown.
        val back = client.postJson("$SQUARE_ES_PATH/rebuild", """{"restoreSlots":["subheadline"]}""").bodyAsText().obj()
        assertEquals(emptyList(), back.getValue("notShown").jsonArray.toList())
        assertEquals(listOf("subheadline" to true), back.getValue("restored").jsonArray.map { it.jsonObject.str("slot") to (it.jsonObject.getValue("shown").jsonPrimitive.content == "true") })
        assertFalse("kind" in back.getValue("restored").jsonArray.single().jsonObject, "a shown slot has no kind")
        assertNull(client.getJson(SQUARE_ES_PATH)["restored"], "the next read has none")
    }

    @Test
    fun `a restore of a slot the layout has no place for says shown false with the kind, and a slot the campaign has no text for says shown false and no kind`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf("hot-cake-mix/large-leaderboard/en")).status)
        val path = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/large-leaderboard/en"
        val view = client.getJson(path)
        assertEquals(setOf("badge", "eyebrow", "subheadline", "legal"), view.getValue("notShown").jsonArray.map { it.jsonObject.str("slot") }.toSet())
        assertTrue(view.getValue("notShown").jsonArray.all { it.jsonObject.str("kind") == "notInLayout" && it.jsonObject.str("reason").startsWith("this layout has no place for ") })
        val restored = client.postJson("$path/rebuild", """{"restoreSlots":["legal","hero"]}""").bodyAsText().obj()
        val legal = restored.getValue("restored").jsonArray.map { it.jsonObject }.first { it.str("slot") == "legal" }
        assertEquals("false" to "notInLayout", legal.getValue("shown").jsonPrimitive.content to legal.str("kind"))
        // The campaign has no text for the slot: nothing was laid out and nothing was dropped, so there is no kind to
        // say.
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(eyebrow = null) }))
        assertEquals(
            HttpStatusCode.OK,
            client.build(GOLDEN, listOf("hot-cake-mix/social-square/en"), mode = "rebuild").status
        )
        val square = client.postJson(
            "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/en/rebuild",
            """{"restoreSlots":["eyebrow"]}"""
        ).bodyAsText().obj()
        val eyebrow = square.getValue("restored").jsonArray.single().jsonObject
        assertEquals("false", eyebrow.getValue("shown").jsonPrimitive.content)
        assertFalse("kind" in eyebrow, "no text for the slot: no kind")
    }

    @Test
    fun `a slot that is both deleted by the person and left out by the layout is one row, deleted, with no reason`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val key = DocKey.parse(SQUARE_ES)!!
        val stored = app.documents.read(GOLDEN, key)!!
        val both = stored.copy(
            layers = stored.layers.filter { it.slot != "legal" && it.slot != "badge" },
            removedSlots = setOf("legal"),
            origin = stored.origin!!.copy(
                dropped = listOf(
                    DroppedSlot("legal", "not enough room at 300 x 45 px", DropKind.NO_ROOM),
                    DroppedSlot("badge", "a badge line is longer than 24 characters", DropKind.TOO_LONG)
                )
            )
        )
        app.documents.write(GOLDEN, key, both)
        val shown = client.getJson(SQUARE_ES_PATH).getValue("notShown").jsonArray.map { it.jsonObject }
        assertEquals(listOf("legal" to "deleted", "badge" to "tooLong"), shown.map { it.str("slot") to it.str("kind") })
        assertFalse("reason" in shown[0], "a deleted slot has no reason, though the layout also left it out")
        assertEquals("a badge line is longer than 24 characters", shown[1].str("reason"))
    }

    @Test
    fun `a slot a stored creative left out says why in the kind written with it, and one stored before kinds existed is read from its sentence`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val key = DocKey.parse(SQUARE_ES)!!
        val stored = app.documents.read(GOLDEN, key)!!
        val without = stored.copy(
            layers = stored.layers.filter { it.slot != "legal" && it.slot != "badge" },
            origin = stored.origin!!.copy(
                dropped = listOf(
                    DroppedSlot("legal", "not enough room at 300 x 45 px", DropKind.NO_ROOM),
                    DroppedSlot("badge", "a badge line is longer than 24 characters"), // written before kinds existed
                    DroppedSlot("legal", "listed twice"),
                    DroppedSlot("headline", "stale record of a slot that is shown")
                )
            )
        )
        app.documents.write(GOLDEN, key, without)
        val shown = client.getJson(SQUARE_ES_PATH).getValue("notShown").jsonArray.map { it.jsonObject }
        assertEquals(listOf("legal" to "noRoom", "badge" to "tooLong"), shown.map { it.str("slot") to it.str("kind") })
        assertEquals("not enough room at 300 x 45 px", shown[0].str("reason"))
        assertEquals(view.getValue("brandRevision"), client.getJson(SQUARE_ES_PATH).getValue("brandRevision"))
    }

    @Test
    fun `the CTA hug width and the group boxes are normalised on save`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val cta = view.document().layer("cta")
        assertEquals("true", cta.getValue("hug").jsonPrimitive.content)

        // A much longer label with the old width: the server sets the width from the label and keeps the anchored edge.
        val relabelled = view.document().changingLayer("cta") { it.withText("text", "Find a store near you today") }
        val longer = relabelled.withLayers(
            relabelled.layers() + listOf(
                group("g1"),
                shape("s1", 10.0, 20.0, 100.0, 50.0).with("groupId" to JsonPrimitive("g1")),
                shape("s2", 300.0, 400.0, 80.0, 60.0).with("groupId" to JsonPrimitive("g1"))
            )
        )
        val saved = client.save(SQUARE_ES_PATH, view, longer)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        val after = saved.bodyAsText().obj().document()
        val hugged = after.layer("cta")
        assertTrue(
            hugged.num("width") > cta.num("width") + 30,
            "the button grew with its label: ${cta.num("width")} -> ${hugged.num("width")}"
        )
        assertEquals(cta.str("anchor"), hugged.str("anchor"))
        if (cta.str("anchor") == "left") assertEquals(cta.num("x"), hugged.num("x"))
        // The server's width is not an override; the label, which the client changed, is.
        assertEquals(listOf("text"), hugged.strings("overrides"))

        val box = after.layer("g1")
        assertEquals(10.0, box.num("x")); assertEquals(20.0, box.num("y"))
        assertEquals(370.0, box.num("width")); assertEquals(440.0, box.num("height"))
        // Saving again with a wrong group box gets it corrected.
        val wrong = after.changingLayer("g1") { it.withNumber("width", 5.0) }
        val again = client.save(SQUARE_ES_PATH, client.getJson(SQUARE_ES_PATH), wrong).bodyAsText().obj().document()
        assertEquals(370.0, again.layer("g1").num("width"))
    }

    @Test
    fun `a save with problems is refused with every problem listed, and nothing is written`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val bad = view.document().changingLayer("headline") { it.with("color" to JsonPrimitive("red")) }
        val error = assertError(client.save(SQUARE_ES_PATH, view, bad), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(error.getValue("details").jsonObject.getValue("problems").jsonArray.any { "red" in it.jsonPrimitive.content })
        // A copy of a template layer that kept its slot.
        val twin = view.document().withLayers(view.document().layers() + view.document().layer("headline").with("id" to JsonPrimitive("headline-2")))
        val twinError = assertError(client.save(SQUARE_ES_PATH, view, twin), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(twinError.getValue("details").jsonObject.getValue("problems").jsonArray.any { "headline" in it.jsonPrimitive.content })
        assertEquals(1L, client.getJson(SQUARE_ES_PATH).document().long("revision"))
        assertError(
            client.save(SQUARE_ES_PATH, view, reset = resetOf("no-such-layer", "x")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.putJson(SQUARE_ES_PATH, """{"baseRevision":1,"document":{"nonsense":true}}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.save("/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/en", view),
            HttpStatusCode.NotFound,
            "not_found"
        )
    }

    @Test
    fun `the client cannot set the revision or how a creative was built`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val doc = view.document()
        val tampered = doc.with(
            "revision" to JsonPrimitive(99),
            "origin" to doc.getValue("origin").jsonObject.with("templateId" to JsonPrimitive("orbit"))
        )
        val saved = client.save(SQUARE_ES_PATH, view, tampered).bodyAsText().obj().document()
        assertEquals(2L, saved.long("revision"))
        assertEquals("arch", saved.getValue("origin").jsonObject.str("templateId"))
    }

    @Test
    fun `a rebuild with a template of its own keeps the choice and refuses an unknown template`() = testApplication {
        application { studioModule(realApp(dir)) }
        client.builtSquare()
        val orbit = client.postJson("$SQUARE_ES_PATH/rebuild", """{"templateId":"orbit"}""")
        assertEquals(HttpStatusCode.OK, orbit.status, orbit.bodyAsText())
        val origin = orbit.bodyAsText().obj().document().getValue("origin").jsonObject
        assertEquals("orbit", origin.str("templateId"))
        assertEquals("true", origin.getValue("templateOverridden").jsonPrimitive.content)
        // A later plain rebuild keeps the document's own template.
        val plain = client
            .postJson("$SQUARE_ES_PATH/rebuild", "{}")
            .bodyAsText()
            .obj()
            .document()
            .getValue("origin")
            .jsonObject
        assertEquals("orbit", plain.str("templateId"))
        assertError(
            client.postJson("$SQUARE_ES_PATH/rebuild", """{"templateId":"nope"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    /**
     * The square with its headline moved and reworded by hand, saved: x and text are overrides. Returns the saved view.
     */
    private suspend fun io.ktor.client.HttpClient.editedSquare(): JsonObject {
        val view = builtSquare()
        val moved = view.document().layer("headline").num("x") + 37.0
        val response = save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withNumber("x", moved).withText("text", "Mi propio titular") })
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        return getJson(SQUARE_ES_PATH)
    }

    private suspend fun io.ktor.client.HttpClient.rebuilt(body: String): JsonObject {
        val response = postJson("$SQUARE_ES_PATH/rebuild", body)
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        return response.bodyAsText().obj()
    }

    @Test
    fun `switching template keeps the words and lets position and style follow the new template`() = testApplication {
        application { studioModule(realApp(dir)) }
        val edited = client.editedSquare()
        val editedHeadline = edited.document().layer("headline")
        assertEquals(setOf("text", "x"), editedHeadline.strings("overrides").toSet())
        val switched = client.rebuilt("""{"templateId":"orbit"}""").document()
        val headline = switched.layer("headline")
        assertEquals("Mi propio titular", headline.str("text"), "the edited words are kept")
        assertEquals(listOf("text"), headline.strings("overrides"), "the moved position is not an override any more")
        assertNotEquals(editedHeadline.num("x"), headline.num("x"), "the position follows the new template")
        // The position is the new template's own: what an unedited document switched to the same template has.
        val englishPath = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/en"
        client.build(GOLDEN, listOf("hot-cake-mix/social-square/en"))
        val fresh = client
            .postJson("$englishPath/rebuild", """{"templateId":"orbit"}""")
            .bodyAsText()
            .obj()
            .document()
            .layer("headline")
        assertEquals(fresh.num("x"), headline.num("x"))
        assertEquals(fresh.num("width"), headline.num("width"))
    }

    @Test
    fun `without a different template every override survives, and keep says it outright`() = testApplication {
        application { studioModule(realApp(dir)) }
        val edited = client.editedSquare().document().layer("headline")
        suspend fun headlineAfter(body: String) = client.rebuilt(body).document().layer("headline")

        val plain = headlineAfter("{}")
        assertEquals(edited.num("x"), plain.num("x"))
        assertEquals(edited.strings("overrides").toSet(), plain.strings("overrides").toSet())
        val same = headlineAfter("""{"templateId":"arch"}""")   // the template it already has
        assertEquals(edited.num("x"), same.num("x"), "naming the template the document has is not a switch")
        assertEquals(edited.strings("overrides").toSet(), same.strings("overrides").toSet())
        // a switch, but the person asked to keep everything
        val all = headlineAfter("""{"templateId":"orbit","keep":"all"}""")
        assertEquals(edited.num("x"), all.num("x"))
        assertEquals(setOf("text", "x"), all.strings("overrides").toSet())
        // keep content on its own, with no template named, drops what is not words or pictures.
        val content = headlineAfter("""{"keep":"content"}""")
        assertEquals(listOf("text"), content.strings("overrides"))
        assertEquals("Mi propio titular", content.str("text"))
        assertNotEquals(edited.num("x"), content.num("x"))
    }

    @Test
    fun `an unknown keep value is a 400 and a rebuild stays as it was`() = testApplication {
        application { studioModule(realApp(dir)) }
        client.editedSquare()
        assertError(
            client.postJson("$SQUARE_ES_PATH/rebuild", """{"keep":"some"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(
            setOf("text", "x"),
            client.getJson(SQUARE_ES_PATH).document().layer("headline").strings("overrides").toSet()
        )
    }

    @Test
    fun `a creative the template cannot lay out is a 422 with the failure`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        // A campaign message far too long for any column: the documents on disk stay, the rebuild says why it cannot.
        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(
            campaign.copy(brief = campaign.brief.copy(translations = mapOf("es-MX" to "Muy largo ".repeat(120))))
        )
        val error = assertError(
            client.postJson("$SQUARE_ES_PATH/rebuild", ""),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals("headline", error.getValue("details").jsonObject.getValue("failure").jsonObject.str("slot"))
        val outcome = client.build(GOLDEN, listOf(SQUARE_ES), "rebuild").bodyAsText().obj()
        assertEquals(0, outcome.getValue("built").jsonArray.size)
        assertEquals("headline", outcome.getValue("failed").jsonArray.single().jsonObject.str("slot"))
        val cell = client
            .getJson("/api/campaigns/$GOLDEN/matrix")
            .getValue("cells")
            .jsonArray
            .map { it.jsonObject }
            .first { it.str("key") == SQUARE_ES }
        assertEquals("true", cell.getValue("exists").jsonPrimitive.content, "the old document is kept")
        assertEquals("headline", cell.getValue("failure").jsonObject.str("slot"))
    }

    @Test
    fun `deleting a document takes its review and approval with it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val key = DocKey("hot-cake-mix", "social-square", "es-MX")
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key))
        assertEquals(HttpStatusCode.NoContent, client.delete(SQUARE_ES_PATH).status)
        assertEquals(HttpStatusCode.NotFound, client.get(SQUARE_ES_PATH).status)
        assertNull(app.reviews.readReview(GOLDEN, key))
        assertFalse(SQUARE_ES in app.reviews.approvals(GOLDEN))
        // Deleting again is harmless; building brings back a new revision 1 with no approval.
        assertEquals(HttpStatusCode.NoContent, client.delete(SQUARE_ES_PATH).status)
        client.builtSquare()
        assertFalse(
            client
                .getJson("/api/campaigns/$GOLDEN/matrix")
                .getValue("cells")
                .jsonArray
                .map { it.jsonObject }
                .first { it.str("key") == SQUARE_ES }
                .getValue("approved")
                .jsonPrimitive.content
                .toBoolean()
        )
    }

    @Test
    fun `identifiers are checked and nothing outside the workspace can be named`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        for (path in listOf(
            "/api/campaigns/$GOLDEN/documents/con/social-square/es-MX",
            "/api/campaigns/$GOLDEN/documents/hot-cake-mix/Social_Square/es-MX",
            "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/en_US",
            "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/..",
            "/api/campaigns/CON/documents/hot-cake-mix/social-square/en",
            "/api/campaigns/..%2f..%2fx/matrix"
        )) {
            val response = client.get(path)
            assertEquals(HttpStatusCode.BadRequest, response.status, path + " -> " + response.bodyAsText())
        }
        // An encoded dot is a spelling the guard refuses before any identifier is looked at (R1).
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/api/campaigns/$GOLDEN/documents/%2e%2e/social-square/en").status
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            client.delete("/api/campaigns/$GOLDEN/documents/con/social-square/en").status
        )
        assertEquals(HttpStatusCode.BadRequest, client.get("$SQUARE_ES_PATH/render.png?scale=3").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("$SQUARE_ES_PATH/download?format=gif").status)
        assertTrue(app.workspace.root.parent.toFile().listFiles().orEmpty().none { it.name == "x" })
    }
}
