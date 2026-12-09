package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.CampaignView
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedPlan
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.num
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.resetOf
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.strings
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.withNumber
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * A creative that exists, made by one design, and what another design does to it: the stacking of the new design is the
 * new design's, whether the other design is only previewed, asked for in a rebuild or what the campaign now follows.
 * Two imported plans that differ in one thing in the tall shape, whether panel-2 is drawn over the picture, stand for
 * two designs a model made. No provider is called.
 */
@Tag("slow")
class SwitchRebuildStudioTest {
    @TempDir
    lateinit var dir: Path

    private val noCalls = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }

    private fun app() = layoutApp(dir, noCalls)

    /**
     * The plan of a recorded answer, with two panels in its tall shape; the second is drawn over the picture when
     * [overPicture].
     */
    private fun planWithSecondPanel(name: String, overPicture: Boolean): String {
        val plan = recordedPlan("good-arch-and-sun")
        val layouts = plan.getValue("layouts").jsonObject
        val tall = layouts.getValue("tall").jsonObject
        val panels = buildJsonArray {
            add(tall.getValue("panels").jsonArray.first())
            add(
                buildJsonObject {
                    put("shape", "ellipse")
                    put("area", buildJsonObject { put("x", 8); put("y", 9); put("w", 3); put("h", 2) })
                    put("color", "primary")
                    put("opacity", 100)
                    put("overPicture", overPicture)
                }
            )
        }
        val changed = JsonObject(plan + ("name" to JsonPrimitive(name)) + ("layouts" to JsonObject(layouts + ("tall" to JsonObject(tall + ("panels" to panels))))))
        return changed.toString()
    }

    private suspend fun HttpClient.importPlan(plan: String): String {
        val response = postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":$plan}")
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val id = response.bodyAsText().obj().str("id")
        assertEquals(HttpStatusCode.OK, postJson("/api/layouts/$id/accept", "").status)
        return id
    }

    private suspend fun HttpClient.campaign() = studioJson
        .decodeFromString<CampaignView>(bodyOf(get("/api/campaigns/$GOLDEN")))
        .campaign

    private suspend fun bodyOf(response: HttpResponse) = response.bodyAsText()

    private suspend fun HttpClient.useTemplate(templateId: String): HttpResponse {
        val current = campaign()

        return putJson(
            "/api/campaigns/$GOLDEN",
            studioJson.encodeToString(UpdateCampaignRequest(current.revision, current.copy(templateId = templateId)))
        )
    }

    private fun tallKey(app: StudioApp): DocKey {
        val c = app.campaigns.require(GOLDEN)
        // The shape that holds panel-2 is the tall layout, which the half-page draws; the story is laid out as a square
        // (StoryFrame.kt), so it would show no difference between the two designs.
        val format = c.formatIds.first { layoutClassOf(app.formats.find(it)!!) == AspectClass.TALL }
        return DocKey("hot-cake-mix", format, "es-MX")
    }

    private fun stored(app: StudioApp, key: DocKey): CreativeDocument = app.documentService.readDocument(GOLDEN, key)!!

    /** What the design makes for the creative from nothing, as the order of its layers. */
    private fun freshIds(app: StudioApp, key: DocKey, templateId: String): List<String> = runBlocking {
        ((app.documentBuilder.freshDocument(
            campaign = app.campaigns.require(GOLDEN),
            key = key,
            templateId = templateId,
            allowCandidate = true
        )) as BuildResult.Built)
            .document.layers
            .mapNotNull { it.slot }
    }

    private fun CreativeDocument.slots() = layers.mapNotNull { it.slot }

    private fun CreativeDocument.positionOf(slot: String) = slots().indexOf(slot)

    @Test
    fun `the preview and the rebuild of a creative with a design that stacks panel-2 differently lay the layers as a new build of that design does`() = testApplication {
        val app = app()
        app.unsplit()
        application { studioModule(app) }
        val under = client.importPlan(planWithSecondPanel("Panels Under", overPicture = false))
        val over = client.importPlan(planWithSecondPanel("Panels Over", overPicture = true))
        assertEquals(HttpStatusCode.OK, client.useTemplate(under).status)
        val key = tallKey(app)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "missing").status)
        val before = stored(app, key)
        assertEquals(under, before.origin!!.templateId)
        assertEquals(freshIds(app, key, under), before.slots())
        assertTrue(
            before.positionOf("panel-2") < before.positionOf("hero"),
            "the first design draws panel-2 under the picture: " + before.slots()
        )
        val wanted = freshIds(app, key, over)
        assertTrue(
            wanted.indexOf("panel-2") > wanted.indexOf("hero"),
            "the second design draws panel-2 over the picture: $wanted"
        )
        assertNotEquals(before.slots(), wanted)

        // (i) The preview of the other design is drawn from the creative merged with it: the order is the other
        // design's.
        val c = app.campaigns.require(GOLDEN)
        val previewed = app.documentBuilder.rebuiltDocument(
            campaign = c,
            key = key,
            current = before,
            templateId = over,
            allowCandidate = true
        ) as BuildResult.Built
        assertEquals(wanted, previewed.document.slots())
        assertEquals(emptyList(), validateDocument(previewed.document))
        val route = "/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=${key.formatId}&locale=es-MX&templateId=$over&scale=0.25"
        assertEquals(HttpStatusCode.OK, client.get(route).status)
        assertEquals(before, stored(app, key), "a preview saves nothing")

        // (ii) The rebuild to the other design saves the same order.
        val rebuilt = client.postJson("/api/campaigns/$GOLDEN/documents/$key/rebuild", "{\"templateId\":\"$over\"}")
        assertEquals(HttpStatusCode.OK, rebuilt.status, rebuilt.bodyAsText())
        val after = stored(app, key)
        assertEquals(over, after.origin!!.templateId)
        assertEquals(wanted, after.slots())
        assertEquals(emptyList(), validateDocument(after))
    }

    @Test
    fun `a creative whose campaign now follows another design is laid in the order of that design by the next rebuild`() = testApplication {
        val app = app()
        app.unsplit()
        application { studioModule(app) }
        val under = client.importPlan(planWithSecondPanel("Panels Under", overPicture = false))
        val over = client.importPlan(planWithSecondPanel("Panels Over", overPicture = true))
        assertEquals(HttpStatusCode.OK, client.useTemplate(under).status)
        val key = tallKey(app)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "missing").status)
        assertTrue(stored(app, key).positionOf("panel-2") < stored(app, key).positionOf("hero"))

        // The campaign changes its design (the change may rebuild the creative by itself; a rebuild after it must leave
        // the same creative).
        assertEquals(HttpStatusCode.OK, client.useTemplate(over).status)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "rebuild").status)
        val after = stored(app, key)
        assertEquals(over, after.origin!!.templateId)
        assertEquals(freshIds(app, key, over), after.slots())
        assertTrue(after.positionOf("panel-2") > after.positionOf("hero"), after.slots().toString())
        assertEquals(emptyList(), validateDocument(after))

        // The service call the build makes, on the creative as it was made under the first design: the same answer.
        val c = app.campaigns.require(GOLDEN)
        val old = (app.documentBuilder.freshDocument(c.copy(templateId = under), key, under) as BuildResult.Built)
            .document
        val rebuilt = app.documentBuilder.rebuiltDocument(c, key, old) as BuildResult.Built
        assertEquals(freshIds(app, key, over), rebuilt.document.slots())
    }

    @Test
    fun `resetting one property on a creative that is left on its old design keeps the other hand edits`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val under = client.importPlan(planWithSecondPanel("Panels Under", overPicture = false))
        val over = client.importPlan(planWithSecondPanel("Panels Over", overPicture = true))
        assertEquals(HttpStatusCode.OK, client.useTemplate(under).status)
        val key = tallKey(app)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "missing").status)
        val path = "/api/campaigns/$GOLDEN/documents/$key"
        val view = client.getJson(path)
        val original = view.document().layer("headline")

        // The person moves the headline and writes its own words: both are recorded as overrides.
        val edited = view.document().changingLayer("headline") { it
            .withNumber("x", it.num("x") + 12)
            .withText("text", "Mis propias palabras") }
        val saved = client.save(path, view, edited)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        val after = saved.bodyAsText().obj()
        assertEquals(listOf("text", "x"), after.document().layer("headline").strings("overrides").sorted())

        // The campaign now follows the other design while the creative stays on its old one (written past Propagation,
        // as a guarded exception leaves it).
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(templateId = over))
        assertEquals(under, stored(app, key).origin!!.templateId)

        val reset = client.save(path, after, reset = resetOf("headline", "text"))
        assertEquals(HttpStatusCode.OK, reset.status, reset.bodyAsText())
        val back = reset.bodyAsText().obj().document().layer("headline")
        assertEquals(original.num("x") + 12, back.num("x"), "the position set by hand survives the reset of the words")
        assertEquals(listOf("x"), back.strings("overrides"))
        assertNotEquals("Mis propias palabras", back.str("text"))
        assertEquals(emptyList(), validateDocument(stored(app, key)))
    }
}
