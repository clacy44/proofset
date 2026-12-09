package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.num
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.strings
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class PropagationTest {
    @TempDir
    lateinit var dir: Path

    private val en = "hot-cake-mix/social-square/en"
    private val leaderboard = "hot-cake-mix/leaderboard/es-MX"
    private fun path(key: String) = "/api/campaigns/$GOLDEN/documents/$key"

    /** This object with the value at [path] replaced, objects copied on the way down. */
    private fun JsonObject.set(path: List<String>, value: JsonElement): JsonObject =
        if (path.size == 1) with(path[0] to value)
        else with(path[0] to (this[path[0]] as? JsonObject ?: JsonObject(emptyMap())).set(path.drop(1), value))

    /** PUT /api/campaigns/{id} with the campaign as stored, changed by [change]. */
    private suspend fun HttpClient.changeCampaign(id: String, change: (JsonObject) -> JsonObject) {
        val campaign = getJson("/api/campaigns/$id").getValue("campaign").jsonObject
        val body = JsonObject(mapOf("baseRevision" to campaign.getValue("revision"), "campaign" to change(campaign))).toString()
        val response = putJson("/api/campaigns/$id", body)
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
    }

    private suspend fun HttpClient.doc(key: String) = getJson(path(key))

    @Test
    fun `a campaign copy change rebuilds linked documents and leaves an overridden text alone`() = testApplication {
        application { studioModule(realApp(dir)) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES, en, leaderboard)).status)
        // The person rewrote the square's headline by hand, so its text is an override.
        val square = client.doc(SQUARE_ES)
        client.save(
            path(SQUARE_ES),
            square,
            square.document().changingLayer("headline") { it.withText("text", "Mi propio titular") }
        )
        val before = client.doc(leaderboard)
        assertEquals("Dale un toque dorado a tus mañanas", before.document().layer("headline").str("text"))

        client.changeCampaign(GOLDEN) { c ->
            c.set(listOf("brief", "translations"), JsonObject(mapOf("es-MX" to JsonPrimitive("Despierta con sabor"))))
                .set(listOf("copy", "es-MX", "cta"), JsonPrimitive("Compra hoy"))
        }
        val leader = client.doc(leaderboard)
        assertEquals(
            "Despierta con sabor",
            leader.document().layer("headline").str("text"),
            "an untouched creative follows the campaign"
        )
        assertEquals("Compra hoy", leader.document().layer("cta").str("text"))
        assertEquals(2L, leader.document().long("revision"))
        val edited = client.doc(SQUARE_ES)
        assertEquals(
            "Mi propio titular",
            edited.document().layer("headline").str("text"),
            "the edited text is left alone"
        )
        assertEquals(listOf("text"), edited.document().layer("headline").strings("overrides"))
        assertEquals(
            "Compra hoy",
            edited.document().layer("cta").str("text"),
            "the rest of that creative still follows"
        )
        // English has its own copy: its headline is the English message, which did not change.
        val english = client.doc(en)
        assertEquals("Make mornings golden", english.document().layer("headline").str("text"))
        assertEquals(1L, english.document().long("revision"), "a creative that comes out the same is not saved again")
    }

    @Test
    fun `a change of the brand's default button text rebuilds the creatives that follow it and leaves one with its own text alone, and writes nothing into the campaign`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        // English has no button text of its own (it follows the brand), Spanish has one.
        client.changeCampaign(GOLDEN) { c -> c
            .set(listOf("copy", "en", "cta"), JsonPrimitive(""))
            .set(listOf("copy", "es-MX", "cta"), JsonPrimitive("Mi propio botón")) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES, en), mode = "rebuild").status)
        assertEquals(
            "Find a store",
            client.doc(en).document().layer("cta").str("text"),
            "the brand's own text is drawn"
        )
        assertEquals("Mi propio botón", client.doc(SQUARE_ES).document().layer("cta").str("text"))
        val campaignFile = app.workspace.root.resolve("campaigns/$GOLDEN/campaign.json")
        val campaignBefore = withContext(Dispatchers.IO) { Files.readAllBytes(campaignFile) }
        val spanishRevision = client.doc(SQUARE_ES).document().long("revision")

        val brand = client.getJson("/api/brands/migasol")
        val meta = brand.getValue("meta").jsonObject
        val adCopy = JsonObject(mapOf(
            "en" to JsonObject(mapOf("cta" to JsonPrimitive("Shop the range"), "legal" to JsonPrimitive("A fictional brand."))),
            "es-MX" to JsonObject(mapOf("cta" to JsonPrimitive("Compra la gama"), "legal" to JsonPrimitive("Una marca ficticia.")))
        ))
        val body = JsonObject(
            mapOf(
                "baseRevision" to meta.getValue("revision"),
                "brand" to brand.getValue("brand").jsonObject.with("adCopy" to adCopy),
                "meta" to meta
            )
        ).toString()
        val saved = client.putJson("/api/brands/migasol", body)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())

        assertEquals(
            "Shop the range",
            client.doc(en).document().layer("cta").str("text"),
            "the creative that follows the brand follows the new text"
        )
        assertEquals(
            "Mi propio botón",
            client.doc(SQUARE_ES).document().layer("cta").str("text"),
            "a creative with its own text keeps it"
        )
        assertEquals(
            spanishRevision,
            client.doc(SQUARE_ES).document().long("revision"),
            "and comes out the same, so it is not saved again"
        )
        assertTrue(
            campaignBefore.contentEquals(withContext(Dispatchers.IO) { Files.readAllBytes(campaignFile) }),
            "campaign.json is byte for byte what it was"
        )
        // A save that changes no default text rebuilds nothing.
        val after = client.getJson("/api/brands/migasol").getValue("meta").jsonObject
        val revision = client.doc(en).document().long("revision")
        val again = JsonObject(
            mapOf(
                "baseRevision" to after.getValue("revision"),
                "brand" to client.getJson("/api/brands/migasol").getValue("brand").jsonObject,
                "meta" to after.with("voice" to JsonPrimitive("Plain"))
            )
        ).toString()
        assertEquals(HttpStatusCode.OK, client.putJson("/api/brands/migasol", again).status)
        assertEquals(revision, client.doc(en).document().long("revision"))
    }

    @Test
    fun `nothing is built when a campaign is created or its brief first becomes complete`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val draft = """{"id":"fresh-one","name":"Fresh","brandId":"migasol","templateId":"arch","brief":{"market":{"region":"Mexico","locale":"es-MX"},
            "audience":"Adults","message":"Hello","translations":{"es-MX":"Hola"},
            "products":[{"id":"only","name":"Only","description":"One product is not enough"}]}}"""
        assertEquals(HttpStatusCode.Created, client.postJson("/api/campaigns", draft).status)
        client.changeCampaign("fresh-one") { c ->
            c.set(listOf("brief", "products"), buildJsonArray {
                add(c.getValue("brief").jsonObject.getValue("products").jsonArray.first())
                add(
                    JsonObject(
                        mapOf(
                            "id" to JsonPrimitive("second"),
                            "name" to JsonPrimitive("Second"),
                            "description" to JsonPrimitive("The second product")
                        )
                    )
                )
            })
        }
        assertEquals(
            emptyList(),
            app.documents.keys("fresh-one"),
            "the brief is complete now, and still nothing is built"
        )
        assertEquals(HttpStatusCode.OK, client.build("fresh-one", null).status)
        assertTrue(app.documents.keys("fresh-one").isNotEmpty())
    }

    @Test
    fun `formats added to a campaign that already has documents are built, and with none they are not`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val extra = app.formats.presets().first { it.id !in app.campaigns.require(GOLDEN).formatIds }.id
        // No documents yet: adding a format builds nothing.
        client.changeCampaign(GOLDEN) { c -> c.set(listOf("formatIds"), JsonArray(c.getValue("formatIds").jsonArray + JsonPrimitive(extra))) }
        assertEquals(emptyList(), app.documents.keys(GOLDEN))
        client.build(GOLDEN, listOf(SQUARE_ES))
        val other = app.formats.presets().first { it.id !in app.campaigns.require(GOLDEN).formatIds }.id
        client.changeCampaign(GOLDEN) { c -> c.set(listOf("formatIds"), JsonArray(c.getValue("formatIds").jsonArray + JsonPrimitive(other))) }
        val built = app.documents.keys(GOLDEN).filter { it.formatId == other }
        val failed = app.documents.failures(GOLDEN).keys.filter { it.contains("/$other/") }
        assertEquals(4, built.size + failed.size, "two products in two locales, each built or recorded as not fitting")
    }

    @Test
    fun `a new hero and a new template reach the documents, and a template of its own is kept`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, en))
        client.postJson("${path(en)}/rebuild", """{"templateId":"orbit"}""")   // this one keeps its own template
        val heroes = app.assets.all().filter { it.brandId == "migasol" && it.productId == "maple-style-syrup" }
        val newHero = heroes.first().id
        val oldHero = client.doc(SQUARE_ES).document().layer("hero").str("asset")
        assertNotEquals(newHero, oldHero)
        client.changeCampaign(GOLDEN) { c ->
            c
                .set(listOf("media", "hot-cake-mix", "heroAssetId"), JsonPrimitive(newHero))
                .set(listOf("templateId"), JsonPrimitive("fullbleed"))
        }
        val square = client.doc(SQUARE_ES).document()
        assertEquals(newHero, square.layer("hero").str("asset"))
        assertEquals("fullbleed", square.getValue("origin").jsonObject.str("templateId"))
        val own = client.doc(en).document()
        assertEquals(
            "orbit",
            own.getValue("origin").jsonObject.str("templateId"),
            "a document with a template of its own keeps it"
        )
        assertEquals(newHero, own.layer("hero").str("asset"), "but follows the campaign's hero")
    }

    @Test
    fun `a brand logo change invalidates the render context and rebuilds the documents of its campaigns`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val firstContext = app.renderContexts.forBrand("migasol")
        val logoBefore = client.doc(SQUARE_ES).document().layer("logo")
        val uploaded = client.upload(pngBytes(600, 100), "wide-logo.png", uploadMeta("migasol", "logo"), "image/png")
        assertEquals(HttpStatusCode.Created, uploaded.status, uploaded.bodyAsText())
        val newLogo = uploaded.bodyAsText().obj().str("id")

        suspend fun saveBrand(change: (JsonObject) -> JsonObject): HttpStatusCode {
            val view = client.getJson("/api/brands/migasol")
            val meta = change(view.getValue("meta").jsonObject)
            val body = JsonObject(mapOf("baseRevision" to view.getValue("meta").jsonObject.getValue("revision"), "brand" to view.getValue("brand"), "meta" to meta)).toString()
            return client.putJson("/api/brands/migasol", body).also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.status
        }
        // A save that leaves the logo alone changes no creative, though the render context is dropped.
        saveBrand { it.set(listOf("voice"), JsonPrimitive("Warm")) }
        assertEquals(1L, client.doc(SQUARE_ES).document().long("revision"))
        assertNotSame(firstContext, app.renderContexts.forBrand("migasol"))

        saveBrand { it.set(listOf("logoAssets", "primary"), JsonPrimitive(newLogo)) }
        assertEquals(newLogo, app.renderContexts.forBrand("migasol").tokens.logos.getValue(LogoVariant.PRIMARY))
        val logoAfter = client.doc(SQUARE_ES)
        assertEquals(2L, logoAfter.document().long("revision"))
        val box = logoAfter.document().layer("logo")
        // A 6:1 logo is a much wider and flatter picture than the 1:1 or so one it replaced.
        assertNotEquals(
            logoBefore.num("width") / logoBefore.num("height"),
            box.num("width") / box.num("height"),
            "the logo's box follows its shape"
        )
    }

    @Test
    fun `a document stored before drop kinds existed keeps its revision and its approval through a rebuild that changes nothing visible, and a real change still writes a new revision`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val key = DocKey.parse("hot-cake-mix/large-leaderboard/en")!!
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(key.toString())).status)
        val built = app.documents.read(GOLDEN, key)!!
        assertTrue(built.origin!!.dropped.isNotEmpty(), "this size drops slots, so there are kinds to lose")
        assertTrue(built.origin.dropped.all { it.kind != null }, "a build writes the kind of every drop")
        // Control: a rebuild of a document written with kinds changes nothing.
        app.documentService.rebuildKeys(app.campaigns.require(GOLDEN), listOf(key))
        assertEquals(
            built.revision,
            app.documents.read(GOLDEN, key)!!.revision,
            "control: a document with kinds is kept"
        )

        // The same creative as an older studio stored it: every drop without a kind.
        app.documents.write(
            GOLDEN,
            key,
            built.copy(origin = built.origin.copy(dropped = built.origin.dropped.map { it.copy(kind = null) })),
            built.revision
        )
        val legacy = app.documents.read(GOLDEN, key)!!
        assertTrue(legacy.origin!!.dropped.all { it.kind == null }, "stored as an older studio stored it")
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key))
        val c = app.campaigns.require(GOLDEN)
        assertEquals(1, app.campaignViews.counts(c).approved, "approved before the rebuild")

        app.documentService.rebuildKeys(c, listOf(key))
        assertEquals(legacy, app.documents.read(GOLDEN, key), "nothing visible changed, so nothing is written")
        assertEquals(1, app.campaignViews.counts(c).approved, "and the approval still counts")

        // A real change to what the creative says is written, as a new revision, and takes the approval with it.
        app.campaigns.write(c.copy(brief = c.brief.copy(message = c.brief.message + " again")))
        app.documentService.rebuildKeys(app.campaigns.require(GOLDEN), listOf(key))
        val changed = app.documents.read(GOLDEN, key)!!
        assertEquals(legacy.revision + 1, changed.revision, "a real change is written")
        assertNotEquals(legacy.layers, changed.layers)
        assertEquals(0, app.campaignViews.counts(app.campaigns.require(GOLDEN)).approved)
    }
}
