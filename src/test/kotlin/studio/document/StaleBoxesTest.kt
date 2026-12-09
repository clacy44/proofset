package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.num
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.withNumber
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Words that are drawn in a creative are the words its column was laid out for. A person who writes a longer headline
 * into a creative, in the editor, owns those words: a later save, rebuild or preview of a design lays the column out
 * for them again, and keeps the boxes the person moved or resized by hand. The designs are three made by a model for
 * the seeded Summer Refresh campaign (src/test/resources/layout-made-by-model/made-*.json); no provider is called.
 */
@Tag("slow")
class StaleBoxesTest {
    @TempDir
    lateinit var dir: Path

    private val noCalls = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
    private val summer = "summer-refresh"
    private val longer = "Refresh your everyday, guaranteed to lift every long summer day"
    private val plans = listOf("made-arch-orbitals", "made-citrus-cocoa-slant", "made-orbit-rays")
    private val formats = listOf(
        "social-square",
        "social-portrait",
        "story",
        "social-landscape",
        "medium-rectangle",
        "skyscraper"
    )

    private fun app() = layoutApp(dir, noCalls)

    private fun key(format: String) = DocKey("citrus-sparkling-water", format, "en")

    private fun path(key: DocKey) = "/api/campaigns/$summer/documents/$key"

    /** Imports the plan [name] into the campaign, accepts it, and returns the id. */
    private suspend fun HttpClient.acceptedPlan(name: String): String {
        val url = checkNotNull(
            StaleBoxesTest::class.java.getResource("/layout-made-by-model/$name.json")
        ) { "no plan $name" }
        val plan = withContext(Dispatchers.IO) { url.readText() }
        val imported = postJson("/api/campaigns/$summer/layouts", "{\"plan\":$plan}")
        assertEquals(HttpStatusCode.Created, imported.status, imported.bodyAsText())
        val id = imported.bodyAsText().obj().str("id")
        assertEquals(HttpStatusCode.OK, postJson("/api/layouts/$id/accept", "").status)
        return id
    }

    /** The campaign follows the design [id], and the creatives of [keys] are built under it. */
    private suspend fun HttpClient.builtUnder(app: StudioApp, id: String, keys: List<DocKey>) {
        val current = app.campaigns.require(summer)
        val updated = putJson(
            "/api/campaigns/$summer",
            studioJson.encodeToString(UpdateCampaignRequest(current.revision, current.copy(templateId = id)))
        )
        assertEquals(HttpStatusCode.OK, updated.status, updated.bodyAsText())
        assertEquals(HttpStatusCode.OK, build(summer, keys.map { it.toString() }, "missing").status)
    }

    /** The pieces of copy of [document] that are too close together, by the rules a design is proved with. */
    private suspend fun StudioApp.problems(document: CreativeDocument, key: DocKey): List<String> {
        val c = campaigns.require(summer)
        return overlapProblems(
            document,
            renderContexts.forBrand(c.brandId).context(key.locale),
            formats.find(key.formatId)!!
        )
    }

    private fun StudioApp.stored(key: DocKey): CreativeDocument = documentService.readDocument(summer, key)!!

    private fun CreativeDocument.layer(slot: String): Layer? = layers.firstOrNull { it.slot == slot }

    private fun Layer.words(): String? = when (this) {
        is Layer.Text -> text
        is Layer.Cta -> text
        else -> null
    }

    /** What the editor saves when a person types [words] into the headline of the creative [key]. */
    private suspend fun HttpClient.typeHeadline(
        key: DocKey,
        words: String,
        also: (JsonObject) -> JsonObject = { it }
    ) {
        val view = getJson(path(key))
        val edited = view.document().changingLayer("headline") { also(it.withText("text", words)) }
        val saved = save(path(key), view, edited)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
    }

    @Test
    fun `a longer headline a person saves in the editor is laid out with its column, in every design and size`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val keys = formats.map(::key)
        for (name in plans) {
            val id = client.acceptedPlan(name)
            client.builtUnder(app, id, keys)
            for (key in keys) {
                assertEquals(emptyList(), app.problems(app.stored(key), key), "$name $key as built")
                client.typeHeadline(key, longer)
                val doc = app.stored(key)
                assertEquals(longer, doc.layer("headline")!!.words(), "$name $key keeps the person's words")
                assertTrue("text" in doc.layer("headline")!!.overrides, "$name $key records the words as an override")
                assertEquals(emptyList(), app.problems(doc, key), "$name $key saved with the longer headline")
            }
        }
    }

    @Test
    fun `a creative whose person wrote the headline is rebuilt, and previewed in another design, for the words it draws`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val keys = formats.map(::key)
        val designs = plans.map { client.acceptedPlan(it) }
        client.builtUnder(app, designs.first(), keys)
        for (key in keys) {
            // The words are written past the save, as a file kept before the save laid the column out again holds them.
            val built = app.stored(key)
            val headline = built.layer("headline") as Layer.Text
            val written = built.copy(layers = built.layers.map { if (it.slot == "headline") headline.copy(text = longer, overrides = headline.overrides + "text") else it })
            app.documents.write(summer, key, written, built.revision)
            val c = app.campaigns.require(summer)
            for (design in designs) {
                val previewed = app.documentBuilder.rebuiltDocument(
                    campaign = c,
                    key = key,
                    current = app.stored(key),
                    templateId = design,
                    allowCandidate = true
                ) as BuildResult.Built
                assertEquals(longer, previewed.document.layer("headline")!!.words(), "$design $key previewed")
                assertEquals(
                    emptyList(),
                    app.problems(previewed.document, key),
                    "$design $key previewed in another design"
                )
            }
            val rebuilt = client.postJson("/api/campaigns/$summer/documents/$key/rebuild", "{}")
            assertEquals(HttpStatusCode.OK, rebuilt.status, rebuilt.bodyAsText())
            assertEquals(emptyList(), app.problems(app.stored(key), key), "$key rebuilt")
        }
    }

    @Test
    fun `the box a person moved or resized by hand is kept when the words are laid out again`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val key = key("social-square")
        client.builtUnder(app, client.acceptedPlan(plans.first()), listOf(key))
        val before = app.stored(key).layer("headline")!!
        client.typeHeadline(key, longer) { it
            .withNumber("x", it.num("x") + 7.0)
            .withNumber("width", it.num("width") - 11.0) }
        val after = app.stored(key).layer("headline")!!
        assertEquals(before.x + 7.0, after.x, "the person's x")
        assertEquals(before.width - 11.0, after.width, "the person's width")
        assertEquals(setOf("text", "width", "x"), after.overrides)
        assertEquals(HttpStatusCode.OK, client.postJson("/api/campaigns/$summer/documents/$key/rebuild", "{}").status)
        val rebuilt = app.stored(key).layer("headline")!!
        assertEquals(after.x, rebuilt.x)
        assertEquals(after.width, rebuilt.width)
        assertEquals(longer, rebuilt.words())
    }

    @Test
    fun `a save that changes no words leaves the layers as the person sent them`() = testApplication {
        val app = app()
        application { studioModule(app) }
        val key = key("social-square")
        client.builtUnder(app, client.acceptedPlan(plans.first()), listOf(key))
        val view = client.getJson(path(key))
        val logo = app.stored(key).layers.first { it.slot == "logo" }
        val moved = view.document().changingLayer(logo.id) { it.withNumber("x", it.num("x") + 3.0) }
        assertEquals(HttpStatusCode.OK, client.save(path(key), view, moved).status)
        val after = app.stored(key)
        assertEquals(logo.x + 3.0, after.layers.first { it.id == logo.id }.x)
        assertEquals(
            app.documentService.readDocument(summer, key)!!.layers.filter { it.slot != "logo" },
            after.layers.filter { it.slot != "logo" }
        )
        assertEquals(view.document().layer("headline").str("text"), after.layer("headline")!!.words())
        assertEquals(emptyList(), app.problems(after, key))
    }
}
