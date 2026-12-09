package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.CampaignView
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedPlan
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir

/**
 * A plan that asks for the headline accent, as a person imports it: the library keeps the word, and a production made
 * with it writes accents. No provider is called.
 */
class TextAccentProductionTest {
    @TempDir
    lateinit var dir: Path

    private val noCalls = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }

    private suspend fun HttpClient.importPlan(plan: JsonObject): String {
        val response = postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + plan + "}")
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val id = response.bodyAsText().obj().str("id")
        assertEquals(HttpStatusCode.OK, postJson("/api/layouts/$id/accept", "").status)
        return id
    }

    private suspend fun HttpClient.useTemplate(templateId: String) {
        val current = studioJson.decodeFromString<CampaignView>(get("/api/campaigns/$GOLDEN").bodyAsText()).campaign
        assertEquals(
            HttpStatusCode.OK,
            putJson(
                "/api/campaigns/$GOLDEN",
                studioJson.encodeToString(
                    UpdateCampaignRequest(current.revision, current.copy(templateId = templateId))
                )
            ).status
        )
    }

    private fun keyOf(app: StudioApp, shape: AspectClass): DocKey {
        val format = app.campaigns.require(GOLDEN).formatIds.first { aspectClassOf(app.formats.find(it)!!) == shape }
        return DocKey("hot-cake-mix", format, "es-MX")
    }

    private fun headlineOf(app: StudioApp, key: DocKey): Layer.Text =
        app.documentService.readDocument(GOLDEN, key)!!.layers.filterIsInstance<Layer.Text>().single { it.slot == "headline" }

    @Test
    fun `a plan that asks for the last line is kept with its word, and every creative made with it draws the line in the color its ground allows`() = testApplication {
        val app = layoutApp(dir, noCalls)
        application { studioModule(app) }
        val plan = JsonObject(recordedPlan("good-arch-and-sun") + ("name" to JsonPrimitive("Accent Last")) + ("headlineAccent" to JsonPrimitive("lastLine")))
        val id = client.importPlan(plan)
        val found = app.layouts.lookup(id) as LayoutLookup.Found
        assertEquals(JsonPrimitive("lastLine"), found.layout.plan["headlineAccent"], "the layout file keeps the word")
        assertEquals(HeadlineAccent.LAST_LINE, found.accepted.plan.headlineAccent)
        client.useTemplate(id)

        for (shape in listOf(AspectClass.TALL, AspectClass.SQUARE)) {
            val key = keyOf(app, shape)
            assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "missing").status)
            val headline = headlineOf(app, key)

            val expected = when (headline.color) {
                "brand:ink" -> "brand:secondary" // the accent is too pale on the surface; the secondary color is not
                "brand:onPrimary" -> "brand:accent"
                else -> error("a headline color this test does not know: " + headline.color)
            }

            assertEquals(TextAccent(AccentLine.LAST, expected), headline.accent, shape.name)
        }
    }

    @Test
    fun `the same plan without the word makes headlines with no accent`() = testApplication {
        val app = layoutApp(dir, noCalls)
        application { studioModule(app) }
        val id = client.importPlan(
            JsonObject(recordedPlan("good-arch-and-sun") + ("name" to JsonPrimitive("Accent None")))
        )
        assertTrue("headlineAccent" !in (app.layouts.lookup(id) as LayoutLookup.Found).layout.plan)
        client.useTemplate(id)
        val key = keyOf(app, AspectClass.SQUARE)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString()), "missing").status)
        assertNull(headlineOf(app, key).accent)
    }
}
