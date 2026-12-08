package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * A campaign has English plus any number of other languages: the languages the brief has text for are the languages of
 * the campaign's views, its expected creatives, its production, its review, its export and the context the layout model
 * is given, not at most two of them.
 */
@Tag("slow")
class ThreeLanguagesTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val formats = listOf("social-square", "leaderboard")
    private val languages = listOf("en", "es-MX", "fr-FR", "de-DE")
    private val headlines = mapOf(
        "en" to "Refresh your everyday",
        "es-MX" to "Refresca tu día",
        "fr-FR" to "Rafraîchis ton quotidien",
        "de-DE" to "Erfrische deinen Alltag"
    )

    /**
     * The seeded Summer Refresh (English and Spanish for Mexico) with a French and a German headline besides, and two
     * formats to keep the run short.
     */
    private fun threeLanguages(app: StudioApp) {
        val c = app.campaigns.require(summer)
        val translations = linkedMapOf(
            "es-MX" to headlines.getValue("es-MX"),
            "fr-FR" to headlines.getValue("fr-FR"),
            "de-DE" to headlines.getValue("de-DE")
        )
        app.campaigns.write(c.copy(formatIds = formats, brief = c.brief.copy(translations = translations)))
    }

    private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

    private suspend fun HttpClient.produce(app: StudioApp) {
        val body = buildJsonObject {
            put("productIds", strings(app.campaigns.require(summer).brief.products.map { it.id }))
            put("formatIds", strings(formats))
            put("provider", "placeholder")
        }
        val job = app.awaitJob(
            postJson("/api/campaigns/$summer/produce", body.toString()).bodyAsText().obj().str("jobId")
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
    }

    private fun keysBody(vararg keys: String) = buildJsonObject { put("keys", strings(keys.toList())) }.toString()

    @Test
    fun `the campaign view, the expected creatives and the matrix have all three languages, in the order English, the market's, the others`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        threeLanguages(app)
        val c = app.campaigns.require(summer)
        assertEquals(languages, app.campaignViews.locales(c))
        assertEquals(c.brief.products.size * formats.size * languages.size, app.campaignViews.expectedKeys(c).size)
        assertEquals(
            languages,
            client.getJson("/api/campaigns/$summer").getValue("locales").jsonArray.map { it.jsonPrimitive.content }
        )
        val matrix = client.getJson("/api/campaigns/$summer/matrix")
        assertEquals(languages, matrix.getValue("locales").jsonArray.map { it.jsonPrimitive.content })
        val cells = matrix.getValue("cells").jsonArray.map { it.jsonObject }
        assertEquals(app.campaignViews.expectedKeys(c).map { it.toString() }, cells.map { it.str("key") })
        assertEquals(languages.toSet(), cells.map { it.str("locale") }.toSet())
    }

    @Test
    fun `a creative of the third language is built, in any letter case of its tag, with its own headline, and a language the campaign lacks is a 404`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        threeLanguages(app)
        val product = app.campaigns.require(summer).brief.products.first().id
        for (locale in listOf("fr-FR", "de-DE")) {
            val key = "$product/social-square/$locale"
            assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key)).status)
            assertEquals(
                headlines.getValue(locale),
                client.getJson("/api/campaigns/$summer/documents/$key").document().layer("headline").str("text")
            )
        }
        // The spelling the campaign has is the one stored and answered, whatever the request's letter case.
        assertEquals(
            "$product/social-square/fr-FR",
            client.getJson("/api/campaigns/$summer/documents/$product/social-square/fr-fr").str("key")
        )
        assertEquals(HttpStatusCode.NotFound, client.build(summer, listOf("$product/social-square/it-IT")).status)
        assertTrue(app.documents.keys(summer).none { it.locale == "it-IT" })
    }

    @Test
    fun `a production makes every creative of all three languages, reviews them, and an export holds them`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        threeLanguages(app)
        client.produce(app)
        val c = app.campaigns.require(summer)
        val expected = app.campaignViews.expectedKeys(c)
        assertEquals(
            expected.map { it.toString() }.sorted(),
            app.documents.keys(summer).map { it.toString() }.sorted(),
            "every creative of every language was produced"
        )
        assertEquals(languages.toSet(), app.documents.keys(summer).map { it.locale }.toSet())
        for (key in expected) {
            val headline = app.documents
                .read(summer, key)!!
                .layers
                .filterIsInstance<TextLayer>()
                .first { it.id == "headline" }
                .text
            assertEquals(headlines.getValue(key.locale), headline, "the headline of $key")
        }
        // The production reviewed them; the review of a language asked for by hand, in another letter case, answers for
        // it too.
        assertTrue(expected.all { app.reviews.readReview(summer, it) != null }, "every creative is reviewed")
        val asked = expected.first { it.locale == "de-DE" }
        val reviewed = client.postJson(
            "/api/campaigns/$summer/review",
            keysBody("${asked.productId}/${asked.formatId}/de-de")
        )
        assertEquals(HttpStatusCode.OK, reviewed.status, reviewed.bodyAsText())
        assertEquals(
            listOf(asked.toString()),
            reviewed.bodyAsText().obj().getValue("results").jsonArray.map { it.jsonObject.str("key") }
        )
        assertEquals(
            expected.size,
            client.postJson("/api/campaigns/$summer/review", "{}").bodyAsText().obj().getValue("results").jsonArray.size
        )
        // Approved, they are exported: one image of each, named by its language.
        expected.forEach { app.reviews.approve(summer, app.approvalOf(summer, it)) }
        val started = client.postJson("/api/campaigns/$summer/exports", """{"selection":"approved","format":"png"}""")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val jobId = started.bodyAsText().obj().str("jobId")
        withTimeout(120.seconds) {
            while (app.jobRunner.find(jobId)?.status?.let { it == JobStatus.QUEUED || it == JobStatus.RUNNING } != false) delay(20.milliseconds)
        }
        val job = client.getJson("/api/jobs/$jobId")
        assertEquals("succeeded", job.str("status"), job.toString())
        val exportId = job.getValue("result").jsonObject.str("exportId")
        val record = client.getJson("/api/campaigns/$summer/exports/$exportId")
        assertEquals(
            expected.map { it.toString() }.sorted(),
            record.getValue("items").jsonArray.map { it.jsonObject.str("key") }.sorted()
        )
        val (zip, bytes) = client.getBytes("/api/campaigns/$summer/exports/$exportId/zip")
        assertEquals(HttpStatusCode.OK, zip.status)
        val names = buildList { ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry }.forEach { add(it.name) } } }
        for (locale in languages) {
            assertEquals(
                c.brief.products.size * formats.size,
                names.count { it.endsWith("_$locale.png") },
                "images of $locale in $names"
            )
        }
    }

    @Test
    fun `the layout model is told all three languages and its design is proved in each`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        threeLanguages(app)
        val context = app.layoutContext(summer)
        assertEquals(languages, context.brief(concept = null, direction = null).languages)
        assertEquals(languages, context.proof.locales)
        assertEquals(languages.toSet(), context.proof.copy.keys)
        assertEquals(headlines.getValue("de-DE"), context.proof.copy.getValue("de-DE").headline)
    }
}
