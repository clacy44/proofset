package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.model.Campaign
import io.github.clacy44.creative.studio.model.CampaignCopy
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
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
 * How the mark travels from the brief to the review: the words a model wrote are marked in the campaign's copy for
 * their language, the review of a creative in that language reports each marked layer as machine-translated, and a
 * person's confirmation or edit takes the mark away. No provider is called.
 */
@Tag("slow")
class MachineTranslatedReviewTest {
    @TempDir
    lateinit var dir: Path

    private suspend fun HttpClient.machineOutcomes(): List<JsonObject> {
        val reviewed = postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        return reviewed.getValue("outcomes").jsonArray.map { it.jsonObject }.filter { it.str("check") == "machine_translated" }
    }

    private fun StudioApp.mark(vararg fields: String, locale: String = "es-MX") {
        val c = campaigns.require(GOLDEN)
        campaigns.write(
            c.copy(copy = c.copy + (locale to c.copy.getValue(locale).copy(machineTranslated = fields.toList())))
        )
    }

    @Test
    fun `a creative whose words are not marked has no machine_translated outcome`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        assertEquals(emptyList(), client.machineOutcomes())
    }

    @Test
    fun `each marked field of the language is reported on its own layer, as information, and the others are not`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        app.mark("headline", "cta")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        val outcomes = client.machineOutcomes()
        assertEquals(
            listOf("headline", "cta"),
            outcomes.map { it.str("layerId") }.sortedBy { listOf("headline", "cta").indexOf(it) }
        )
        assertTrue(outcomes.all { it.str("status") == "info" }, outcomes.toString())
        assertTrue(outcomes.all { "was machine-translated: have someone who reads the language check it." in it.str("message") }, outcomes.toString())
    }

    @Test
    fun `a mark on another language is not reported on this creative`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        app.mark("headline", "cta", locale = "en")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        assertEquals(emptyList(), client.machineOutcomes())
    }

    @Test
    fun `words a person changed by hand in the editor are no longer marked, the others still are`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        app.mark("headline", "cta")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        val view = client.getJson(SQUARE_ES_PATH)
        assertEquals(
            HttpStatusCode.OK,
            client.save(
                SQUARE_ES_PATH,
                view,
                view.document().changingLayer("headline") { it.withText("text", "Dorado cada mañana") }
            ).status
        )
        assertEquals(listOf("cta"), client.machineOutcomes().map { it.str("layerId") })
    }

    @Test
    fun `once the mark is cleared the next review has no such outcome`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        app.mark("headline")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        assertEquals(listOf("headline"), client.machineOutcomes().map { it.str("layerId") })
        app.mark()
        assertEquals(emptyList(), client.machineOutcomes())
    }

    @Test
    fun `the mark is saved with the campaign and read back, and a file written before it existed reads as none`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.getJson("/api/campaigns/$GOLDEN")
        val campaign = view.getValue("campaign").jsonObject
        suspend fun put(marked: List<String>): HttpStatusCode {
            val copy = campaign.getValue("copy").jsonObject
            val es = copy.getValue("es-MX").jsonObject
            val changed = JsonObject(campaign + ("copy" to JsonObject(copy + ("es-MX" to JsonObject(es + ("machineTranslated" to buildJsonArray { marked.forEach { add(JsonPrimitive(it)) } }))))))
            val revision = app.campaigns.require(GOLDEN).revision
            return client.putJson(
                "/api/campaigns/$GOLDEN",
                buildJsonObject { put("baseRevision", revision); put("campaign", changed) }.toString()
            ).status
        }
        assertEquals(HttpStatusCode.OK, put(listOf("headline", "badge")))
        assertEquals(
            listOf("headline", "badge"),
            app.campaigns.require(GOLDEN).copy.getValue("es-MX").machineTranslated
        )
        assertEquals(HttpStatusCode.OK, put(emptyList()))
        assertEquals(emptyList(), app.campaigns.require(GOLDEN).copy.getValue("es-MX").machineTranslated)
        assertEquals(
            emptyList(),
            studioJson
                .decodeFromString(CampaignCopy.serializer(), """{"eyebrow":"Nuevo en México"}""")
                .machineTranslated
        )
    }
}
