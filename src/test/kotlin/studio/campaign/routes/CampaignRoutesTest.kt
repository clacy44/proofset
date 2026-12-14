package io.github.clacy44.creative.studio.campaign.routes

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.pipeline.model.parseBrief
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignStatus
import io.github.clacy44.creative.studio.campaign.model.CampaignSummary
import io.github.clacy44.creative.studio.campaign.model.CampaignView
import io.github.clacy44.creative.studio.campaign.model.HeroState
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.documentReferencing
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class CampaignRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun view(text: String): CampaignView = studioJson.decodeFromString(text)

    @Test
    fun `the seeded list has the four demonstration campaigns with brand names, status and counts`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val list = studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns"))
        assertEquals(setOf("summer-refresh", "migasol-golden-mornings", "turn-it-up", "own-the-climb", "skin-simplified"), list.map { it.id }.toSet())
        val summer = list.first { it.id == "summer-refresh" }
        assertEquals("Summer Refresh", summer.name)
        assertEquals("Larkwell", summer.brandName)
        assertEquals("larkwell", summer.brandId)
        assertEquals(CampaignStatus.READY, summer.status)
        assertTrue(summer.seeded)
        assertFalse(summer.archived)
        assertNull(summer.coverKey)
        // 2 products x 15 default formats x 2 locales (en and es-MX)
        assertEquals(60, summer.counts.expected)
        assertEquals(0, summer.counts.documents)
        assertEquals("MigaSol", list.first { it.id == "migasol-golden-mornings" }.brandName)
    }

    @Test
    fun `one seeded campaign comes back as a view with locales, no brief problems and counts`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val v = view(client.getText("/api/campaigns/migasol-golden-mornings"))
        assertEquals(listOf("en", "es-MX"), v.locales)
        assertEquals(emptyList(), v.briefProblems)
        assertEquals(CampaignStatus.READY, v.status)
        assertEquals("arch", v.campaign.templateId)
        assertEquals(60, v.counts.expected)
        assertError(client.get("/api/campaigns/no-such-campaign"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `ids that break the id rules are 400 on the campaign routes`() = testApplication {
        application { studioModule(testApp(dir)) }

        for (bad in listOf("Upper", "a_b", "-lead", "trail-", "a--b", "con", "nul", "com1", "lpt9", "a".repeat(65))) {
            assertError(client.get("/api/campaigns/$bad"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.delete("/api/campaigns/$bad"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.get("/api/campaigns/$bad/brief.json"), HttpStatusCode.BadRequest, "bad_request")
            assertError(
                client.postJson("/api/campaigns/$bad/duplicate", """{"id":"ok","name":"x"}"""),
                HttpStatusCode.BadRequest,
                "bad_request"
            )
        }

        assertError(client.postJson("/api/campaigns", campaignJson("con")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson("/api/campaigns", campaignJson("Bad Id")), HttpStatusCode.BadRequest, "bad_request")
        // An encoded dot is a spelling the guard refuses before any identifier is looked at; the plain one is a
        // bad identifier.
        assertError(client.get("/api/campaigns/%2e%2e"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/campaigns/.."), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson("/api/campaigns/import?brandId=Bad_Brand", "{}"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `creating a campaign writes campaign json and a brief that the pipeline parses`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val response = client.postJson("/api/campaigns", campaignJson("spring-sale"))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val v = view(response.bodyAsText())
        assertEquals(CampaignStatus.READY, v.status)
        assertEquals(emptyList(), v.briefProblems)
        assertEquals(0L, v.campaign.revision)
        assertFalse(v.campaign.seeded)
        assertEquals("diagonal", v.campaign.templateId) // the brand's template
        assertEquals(app.formats.presets().filter { it.inDefaultSet }.map { it.id }, v.campaign.formatIds)
        val brief = parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/spring-sale/brief.json")) })
        assertEquals("spring-sale", brief.campaignId)
        assertEquals("Test everything", brief.message)
        assertEquals(listOf("alpha", "beta"), brief.products.map { it.id })
        assertEquals(HttpStatusCode.OK, client.get("/api/campaigns/spring-sale/brief.json").status)
    }

    @Test
    fun `an incomplete brief makes a draft with the pipeline's own wording, and writes no brief file`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val body = campaignJson("draft-one").replace("\"message\":\"Test everything\"", "\"message\":\" \"")
        val response = client.postJson("/api/campaigns", body)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val v = view(response.bodyAsText())
        assertEquals(CampaignStatus.DRAFT, v.status)
        assertEquals(listOf("message must not be blank, but is \" \""), v.briefProblems)
        assertFalse(Files.exists(app.workspace.root.resolve("campaigns/draft-one/brief.json")))
        val error = assertError(client.get("/api/campaigns/draft-one/brief.json"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals(
            v.briefProblems,
            error["details"]!!.jsonObject["problems"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
    }

    @Test
    fun `a draft whose product id cannot be a folder name is saved and still viewable and listed`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val response = client.postJson(
            "/api/campaigns",
            campaignJson("odd").replace("\"id\":\"alpha\"", "\"id\":\"Bad Id\"")
        )
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val v = view(response.bodyAsText())
        assertEquals(CampaignStatus.DRAFT, v.status)
        assertTrue(v.briefProblems.any { it.startsWith("product id must be lowercase") }, v.briefProblems.toString())
        assertEquals(CampaignStatus.DRAFT, view(client.getText("/api/campaigns/odd")).status)
        assertTrue(
            studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns")).any { it.id == "odd" }
        )
    }

    @Test
    fun `a market locale or translation locale that is not a plain tag is refused, because it becomes a file name`() = testApplication {
        application { studioModule(seededApp(dir)) }
        assertError(
            client.postJson(
                "/api/campaigns",
                campaignJson("loc-1").replace("\"locale\":\"es-MX\"", "\"locale\":\"../x\"")
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson(
                "/api/campaigns",
                campaignJson("loc-2").replace("\"es-MX\":\"Prueba todo\"", "\"es MX\":\"Prueba todo\"")
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("loc-3", extra = ",'copy':{'..':{'cta':'x'}}")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `creating checks the brand, the id, the formats, the template and the media`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        assertError(
            client.postJson("/api/campaigns", campaignJson("c1", brandId = "ghost")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("summer-refresh")),
            HttpStatusCode.Conflict,
            "conflict"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c2", extra = ",'formatIds':['nonesuch']")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c3", extra = ",'formatIds':[]")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c4", extra = ",'templateId':'block'")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson(
                "/api/campaigns",
                campaignJson("c5", extra = ",'media':{'alpha':{'heroAssetId':'ast_k2m9q4x1c8p7'}}")
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c6", extra = ",'media':{'zeta':{}}")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c7", name = "   ")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/campaigns", campaignJson("c8", extra = ",'surprise':1")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.postJson("/api/campaigns", "{not json"), HttpStatusCode.BadRequest, "bad_request")
        assertTrue(Files.notExists(app.workspace.root.resolve("campaigns/c1")))
        // an asset of another brand cannot be a campaign's hero
        val otherBrandAsset = app.brands.readMeta("migasol")!!.logoAssets.values.first()
        assertError(
            client.postJson(
                "/api/campaigns",
                campaignJson("c9", extra = ",'media':{'alpha':{'heroAssetId':'$otherBrandAsset'}}")
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `a campaign can be created with its own formats, template, copy and media`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val hero = app.campaigns.require("summer-refresh").media.getValue("citrus-sparkling-water").heroAssetId!!
        val extra = ",'objective':'Sell more','templateId':'orbit','formatIds':['story','social-square'],'copy':{'en':{'cta':'Go','badge':['New']}},'media':{'alpha':{'heroAssetId':'$hero'}}"
        val response = client.postJson("/api/campaigns", campaignJson("custom", extra = extra))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val c = view(response.bodyAsText()).campaign
        assertEquals("Sell more", c.objective)
        assertEquals("orbit", c.templateId)
        assertEquals(listOf("story", "social-square"), c.formatIds)
        assertEquals("Go", c.copy.getValue("en").cta)
        assertEquals(hero, c.media.getValue("alpha").heroAssetId)
        // 2 products x 2 formats x 2 locales
        assertEquals(8, view(client.getText("/api/campaigns/custom")).counts.expected)
    }

    @Test
    fun `archived campaigns are listed only when asked for`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val archived = view(client.post("/api/campaigns/summer-refresh/archive").bodyAsText())
        assertEquals(CampaignStatus.ARCHIVED, archived.status)
        assertTrue(archived.campaign.archived)
        assertEquals(1L, archived.campaign.revision)
        assertEquals(
            setOf("migasol-golden-mornings", "turn-it-up", "own-the-climb", "skin-simplified"),
            studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns")).map { it.id }.toSet()
        )
        assertEquals(listOf("summer-refresh"), studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns?archived=true")).map { it.id })
        assertError(client.get("/api/campaigns?archived=maybe"), HttpStatusCode.BadRequest, "bad_request")
        val back = view(client.post("/api/campaigns/summer-refresh/unarchive").bodyAsText())
        assertEquals(CampaignStatus.READY, back.status)
        assertEquals(2L, back.campaign.revision)
        assertEquals(5, studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns")).size)
        // archiving twice changes nothing
        client.post("/api/campaigns/summer-refresh/archive")
        assertEquals(3L, app.campaigns.require("summer-refresh").revision)
        client.post("/api/campaigns/summer-refresh/archive")
        assertEquals(3L, app.campaigns.require("summer-refresh").revision)
    }

    @Test
    fun `an update with the current revision saves, bumps the revision and rewrites the brief, keeping what the server owns`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val saved = mutableListOf<Pair<Campaign?, Campaign>>()
        app.hooks.campaignSaved = { before, after -> saved += before to after }
        val current = view(client.getText("/api/campaigns/summer-refresh")).campaign
        val edited = current.copy(
            name = "Summer Refresh 2",
            seeded = false,
            revision = 99,
            archived = true,
            createdAt = "1999-01-01T00:00:00Z",
            brief = current.brief.copy(message = "Refresh everything")
        )
        val response = client.putJson(
            "/api/campaigns/summer-refresh",
            studioJson.encodeToString(UpdateCampaignRequest(0, edited))
        )
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val next = view(response.bodyAsText()).campaign
        assertEquals("Summer Refresh 2", next.name)
        assertEquals(1L, next.revision)
        assertTrue(next.seeded)
        assertFalse(next.archived)
        assertEquals(current.createdAt, next.createdAt)
        assertTrue(next.updatedAt >= current.updatedAt)
        assertEquals(
            "Refresh everything",
            parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/summer-refresh/brief.json")) }).message
        )
        assertEquals(1, saved.size)
        assertEquals(0L, saved[0].first!!.revision)
        assertEquals(1L, saved[0].second.revision)
    }

    @Test
    fun `a stale update is 409 revision_conflict with the current revision, and changes nothing`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val current = view(client.getText("/api/campaigns/summer-refresh")).campaign
        assertEquals(
            HttpStatusCode.OK,
            client.putJson(
                "/api/campaigns/summer-refresh",
                studioJson.encodeToString(UpdateCampaignRequest(0, current.copy(name = "A")))
            ).status
        )
        val error = assertError(
            client.putJson(
                "/api/campaigns/summer-refresh",
                studioJson.encodeToString(UpdateCampaignRequest(0, current.copy(name = "B")))
            ),
            HttpStatusCode.Conflict,
            "revision_conflict"
        )
        assertEquals(1L, error["details"]!!.jsonObject["currentRevision"]!!.jsonPrimitive.content.toLong())
        assertEquals("A", app.campaigns.require("summer-refresh").name)
    }

    @Test
    fun `an update to an invalid brief is saved as a draft and keeps the previous brief file`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val current = view(client.getText("/api/campaigns/summer-refresh")).campaign
        val broken = current.copy(brief = current.brief.copy(audience = ""))
        val response = client.putJson(
            "/api/campaigns/summer-refresh",
            studioJson.encodeToString(UpdateCampaignRequest(0, broken))
        )
        assertEquals(CampaignStatus.DRAFT, view(response.bodyAsText()).status)
        val onDisk = parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/summer-refresh/brief.json")) })
        assertEquals(loadBrief(Path.of("examples/larkwell/brief.json")).audience, onDisk.audience)
    }

    @Test
    fun `an update names the campaign in the address and checks what the body says`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val current = view(client.getText("/api/campaigns/summer-refresh")).campaign
        assertError(
            client.putJson(
                "/api/campaigns/migasol-golden-mornings",
                studioJson.encodeToString(UpdateCampaignRequest(0, current))
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.putJson(
                "/api/campaigns/ghost",
                studioJson.encodeToString(UpdateCampaignRequest(0, current.copy(id = "ghost")))
            ),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.putJson(
                "/api/campaigns/summer-refresh",
                studioJson.encodeToString(UpdateCampaignRequest(0, current.copy(formatIds = listOf("nonesuch"))))
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.putJson("/api/campaigns/summer-refresh", """{"baseRevision":0}"""), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(0L, app.campaigns.require("summer-refresh").revision)
    }

    @Test
    fun `duplicate copies the campaign and its documents but not reviews, approvals or runs`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val key = DocKey("citrus-sparkling-water", "social-square", "en")
        app.documents.write("summer-refresh", key, documentReferencing("ast_k2m9q4x1c8p7"))
        app.reviews.writeReview("summer-refresh", key, app.reviewOf("summer-refresh", key, Status.PASS))
        app.reviews.approve("summer-refresh", app.approvalOf("summer-refresh", key))
        val response = client.postJson("/api/campaigns/summer-refresh/duplicate", """{"id":"summer-refresh-b","name":"Summer Refresh B"}""")
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val copy = view(response.bodyAsText())
        assertEquals("summer-refresh-b", copy.campaign.id)
        assertEquals("Summer Refresh B", copy.campaign.name)
        assertEquals(0L, copy.campaign.revision)
        assertFalse(copy.campaign.seeded)
        assertEquals(1, copy.counts.documents)
        assertEquals(1L, app.documents.revision("summer-refresh-b", key))
        assertNull(app.reviews.readReview("summer-refresh-b", key))
        assertEquals(emptyMap(), app.reviews.approvals("summer-refresh-b"))
        assertEquals(
            "summer-refresh-b",
            parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/summer-refresh-b/brief.json")) }).campaignId
        )
        assertEquals(
            key.toString(),
            studioJson
                .decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns"))
                .first { it.id == "summer-refresh-b" }
                .coverKey
        )
        assertError(
            client.postJson("/api/campaigns/summer-refresh/duplicate", """{"id":"summer-refresh-b","name":"again"}"""),
            HttpStatusCode.Conflict,
            "conflict"
        )
        assertError(
            client.postJson("/api/campaigns/ghost/duplicate", """{"id":"ghost-b","name":"x"}"""),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.postJson("/api/campaigns/summer-refresh/duplicate", """{"id":"Bad Id","name":"x"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `delete removes the campaign but leaves the library's assets, and is refused while a run is going`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val assetsBefore = app.assets.all().size
        val job = Job(
            "job_k2m9q4x1c8p7",
            JobKind.PRODUCE,
            "summer-refresh",
            JobStatus.RUNNING,
            buildJsonObject { put("x", 1) },
            "2026-01-01T00:00:00Z"
        )
        app.jobs.put(job)
        assertError(client.delete("/api/campaigns/summer-refresh"), HttpStatusCode.Conflict, "conflict")
        assertTrue(app.campaigns.exists("summer-refresh"))
        app.jobs.put(job.copy(status = JobStatus.SUCCEEDED))
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/campaigns/summer-refresh").status)
        assertFalse(Files.exists(app.workspace.root.resolve("campaigns/summer-refresh")))
        assertEquals(assetsBefore, app.assets.all().size)
        assertError(client.delete("/api/campaigns/summer-refresh"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `import reads a pipeline brief, fills in the brand's defaults and 422s with the pipeline's problems`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val brief = withContext(Dispatchers.IO) { Files.readString(Path.of("examples/migasol/brief.json")) }
        val response = client.postJson("/api/campaigns/import?brandId=migasol", brief)
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val c = view(response.bodyAsText()).campaign
        assertEquals("buenas-mananas", c.id)
        assertEquals("Buenas mananas", c.name)
        assertEquals("migasol", c.brandId)
        assertEquals("Good mornings start here", c.brief.message)
        assertEquals(2, c.brief.products.size)
        assertEquals(
            "buenas-mananas",
            parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/buenas-mananas/brief.json")) }).campaignId
        )
        val taken = assertError(client.postJson("/api/campaigns/import?brandId=migasol", brief), HttpStatusCode.Conflict, "conflict")
        val details = taken["details"]!!.jsonObject
        assertEquals("buenas-mananas", details["existingId"]!!.jsonPrimitive.content)
        assertEquals("Buenas mananas", details["existingName"]!!.jsonPrimitive.content)
        assertEquals("buenas-mananas-2", details["suggestedId"]!!.jsonPrimitive.content)

        val renamed = client.postJson("/api/campaigns/import?brandId=migasol&asId=buenas-mananas-2", brief)
        assertEquals(HttpStatusCode.Created, renamed.status, renamed.bodyAsText())
        assertEquals("buenas-mananas-2", view(renamed.bodyAsText()).campaign.id)
        assertEquals(
            "buenas-mananas-2",
            parseBrief(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("campaigns/buenas-mananas-2/brief.json")) }).campaignId
        )
        val again = assertError(client.postJson("/api/campaigns/import?brandId=migasol", brief), HttpStatusCode.Conflict, "conflict")
        assertEquals("buenas-mananas-3", again["details"]!!.jsonObject["suggestedId"]!!.jsonPrimitive.content)
        assertError(client.postJson("/api/campaigns/import?brandId=migasol&asId=Bad_Id", brief), HttpStatusCode.BadRequest, "bad_request")

        val bad = client.postJson("/api/campaigns/import?brandId=migasol", """{"campaignId":"Bad Id","market":{"region":"","locale":"es-MX"},"audience":"a","message":"m","products":[]}""")
        val error = assertError(bad, HttpStatusCode.UnprocessableEntity, "invalid")
        val problems = error["details"]!!.jsonObject["problems"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue(problems.any { it.startsWith("campaignId must be lowercase") }, problems.toString())
        assertTrue(problems.any { it.startsWith("market.region must not be blank") }, problems.toString())
        assertTrue(problems.any { it.startsWith("at least two products") }, problems.toString())
        assertError(client.postJson("/api/campaigns/import?brandId=migasol", "[]"), HttpStatusCode.UnprocessableEntity, "invalid")
        assertError(client.postJson("/api/campaigns/import", brief), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson("/api/campaigns/import?brandId=ghost", brief), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a 64-character campaign id taken twice still gets a suggestion that is a valid id of at most 64 characters`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val longId = "a".repeat(64)
        val brief = withContext(Dispatchers.IO) { Files.readString(Path.of("examples/migasol/brief.json")) }
            .replace("\"buenas-mananas\"", "\"$longId\"")
        assertEquals(HttpStatusCode.Created, client.postJson("/api/campaigns/import?brandId=migasol", brief).status)
        val taken = assertError(client.postJson("/api/campaigns/import?brandId=migasol", brief), HttpStatusCode.Conflict, "conflict")
        val suggested = taken["details"]!!.jsonObject["suggestedId"]!!.jsonPrimitive.content
        assertTrue(suggested.length <= 64, suggested)
        assertEquals(suggested, requireSlug("suggestedId", suggested))
        assertTrue(suggested.endsWith("-2"), suggested)
    }

    @Test
    fun `the downloads are attachments of the brief the pipeline reads and of the campaign`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val brief = client.get("/api/campaigns/summer-refresh/brief.json")
        assertEquals(HttpStatusCode.OK, brief.status)
        assertTrue(brief.headers[HttpHeaders.ContentDisposition]!!.contains("summer-refresh-brief.json"))
        assertEquals("nosniff", brief.headers["X-Content-Type-Options"])
        assertEquals(loadBrief(Path.of("examples/larkwell/brief.json")), parseBrief(brief.bodyAsText()))
        val campaign = client.get("/api/campaigns/summer-refresh/campaign.json")
        assertTrue(campaign.headers[HttpHeaders.ContentDisposition]!!.contains("summer-refresh-campaign.json"))
        assertEquals("summer-refresh", campaign.bodyAsText().obj()["id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `status follows the documents, reviews and approvals of the expected keys`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val c = app.campaigns.require("summer-refresh")
        val keys = app.campaignViews.expectedKeys(c)
        assertEquals(60, keys.size)
        assertEquals(DocKey("citrus-sparkling-water", "social-square", "en"), keys.first())

        // some documents: in production, with a review that blocks and one that warns, and a layout failure
        keys.take(3).forEach { app.documents.write(c.id, it, documentReferencing("ast_k2m9q4x1c8p7")) }
        app.reviews.writeReview(c.id, keys[0], app.reviewOf(c.id, keys[0], Status.BLOCKING))
        app.reviews.writeReview(c.id, keys[1], app.reviewOf(c.id, keys[1], Status.WARNING))
        // stale: not counted
        app.reviews.writeReview(c.id, keys[2], app.reviewOf(c.id, keys[2], Status.BLOCKING, revision = 0))
        app.documents.setFailure(
            c.id,
            keys[10],
            LayoutFailure(
                "diagonal",
                keys[10].formatId,
                keys[10].productId,
                keys[10].locale,
                "headline",
                "no room"
            )
        )
        var v = view(client.getText("/api/campaigns/summer-refresh"))
        assertEquals(CampaignStatus.IN_PRODUCTION, v.status)
        assertEquals(60, v.counts.expected)
        assertEquals(3, v.counts.documents)
        assertEquals(1, v.counts.failed)
        assertEquals(1, v.counts.blocking)
        assertEquals(1, v.counts.warnings)
        assertEquals(0, v.counts.approved)

        // approvals count only at the document's current revision
        app.reviews.approve(c.id, app.approvalOf(c.id, keys[0]))
        app.reviews.approve(c.id, app.approvalOf(c.id, keys[1], revision = 7)) // stale
        v = view(client.getText("/api/campaigns/summer-refresh"))
        assertEquals(1, v.counts.approved)

        // every expected key built and approved: approved
        keys.forEach {
            if (!app.documents.exists(c.id, it))
                app.documents.write(c.id, it, documentReferencing("ast_k2m9q4x1c8p7"))

            app.reviews.approve(c.id, app.approvalOf(c.id, it))
        }
        v = view(client.getText("/api/campaigns/summer-refresh"))
        assertEquals(CampaignStatus.APPROVED, v.status)
        assertEquals(60, v.counts.approved)
        assertEquals(
            DocKey("citrus-sparkling-water", "social-square", "en").toString(),
            studioJson
                .decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns"))
                .first { it.id == "summer-refresh" }
                .coverKey
        )
    }

    // ---- S3: the brief's problems, with their fields

    @Test
    fun `the brief issues are the brief problems again, in the same order, each with a field and a kind`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val body = campaignJson("issues-one").replace("\"message\":\"Test everything\"", "\"message\":\" \"")
        val v = view(client.postJson("/api/campaigns", body).bodyAsText())
        assertEquals(v.briefProblems, v.briefIssues.map { it.message })
        assertEquals(listOf("message" to ProblemKind.BLANK), v.briefIssues.map { it.field to it.kind })
        assertEquals(v.briefProblems, view(client.getText("/api/campaigns/issues-one")).briefIssues.map { it.message })
        val one = view(
            client.postJson(
                "/api/campaigns",
                campaignJson("issues-two").replace(
                    ",{\"id\":\"beta\",\"name\":\"Beta\",\"description\":\"The second product\"}",
                    ""
                )
            ).bodyAsText()
        )
        assertEquals(
            listOf(InputProblem("products", ProblemKind.TOO_FEW, one.briefProblems.single(), limit = 2, actual = 1)),
            one.briefIssues
        )
        val clean = view(client.getText("/api/campaigns/summer-refresh"))
        assertEquals(emptyList(), clean.briefIssues)
        // A product with a blank name and a doubled id: one issue each, with the product's position and its field.
        val odd = view(
            client.postJson(
                "/api/campaigns",
                campaignJson("issues-three").replace("\"name\":\"Alpha\"", "\"name\":\" \"").replace(
                    "\"id\":\"beta\"",
                    "\"id\":\"alpha\""
                )
            ).bodyAsText()
        )
        assertEquals(odd.briefProblems, odd.briefIssues.map { it.message })
        assertTrue(
            odd.briefIssues.any { it.field == "products.name" && it.kind == ProblemKind.BLANK && it.index == 0 },
            odd.briefIssues.toString()
        )
        assertTrue(
            odd.briefIssues.any { it.field == "products.id" && it.kind == ProblemKind.DUPLICATE && it.index == 1 },
            odd.briefIssues.toString()
        )
    }

    @Test
    fun `a refusal of the campaign's own fields says which field, of what kind, and the limit and the actual where there are numbers`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val none = assertError(
            client.postJson("/api/campaigns", campaignJson("c3", extra = ",'formatIds':[]")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        val issue = none
            .getValue("details")
            .jsonObject
            .getValue("issues")
            .jsonArray
            .map { studioJson.decodeFromJsonElement<InputProblem>(it) }
            .first()
        assertEquals("formatIds", issue.field)
        assertEquals(ProblemKind.TOO_FEW, issue.kind)
        assertEquals(1, issue.limit)
        assertEquals(0, issue.actual)
        val unknown = assertError(
            client.postJson("/api/campaigns", campaignJson("c2", extra = ",'formatIds':['nonesuch']")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        val unk = unknown
            .getValue("details")
            .jsonObject
            .getValue("issues")
            .jsonArray
            .map { studioJson.decodeFromJsonElement<InputProblem>(it) }
            .single()
        assertEquals("formatIds" to ProblemKind.UNKNOWN, unk.field to unk.kind)
        assertEquals("nonesuch", unk.key)
        val long = assertError(
            client.postJson("/api/campaigns", campaignJson("c4", name = "n".repeat(121))),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        val tooLong = long
            .getValue("details")
            .jsonObject
            .getValue("issues")
            .jsonArray
            .map { studioJson.decodeFromJsonElement<InputProblem>(it) }
            .single()
        assertEquals(InputProblem("name", ProblemKind.TOO_LONG, tooLong.message, limit = 120, actual = 121), tooLong)
        val reserved = assertError(
            client.postJson("/api/campaigns", campaignJson("con")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(
            ProblemKind.RESERVED,
            studioJson.decodeFromJsonElement<InputProblem>(
                reserved.getValue("details").jsonObject.getValue("issues").jsonArray.single()
            ).kind
        )
    }

    // ---- S4: what each product's hero is

    private suspend fun heroesOf(client: HttpClient, id: String): Map<String, HeroState> = view(
        client.getText("/api/campaigns/$id")
    ).heroes

    @Test
    fun `each product's hero is none, a photo, a generated picture or a stand-in, by what the chosen asset is`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val summer = app.campaigns.require("summer-refresh")
        val products = summer.brief.products.map { it.id }
        val first = products[0]
        val second = products[1]
        // The seeded campaign draws its photos.
        // (The seed records the second product's picture as pipeline output, the first one's as a photo.)
        assertEquals(mapOf(products[0] to HeroState.PHOTO, products[1] to HeroState.GENERATED), heroesOf(client, "summer-refresh").filterKeys { it in products })
        fun choose(assetId: String?) = app.campaigns.write(
            app.campaigns.require("summer-refresh").let { c ->
                c.copy(media = c.media + (first to ProductMedia(heroAssetId = assetId)))
            }
        )
        choose(null)
        assertEquals(HeroState.NONE, heroesOf(client, "summer-refresh").getValue(first))
        choose("ast_aaaaaaaaaaaa")
        assertEquals(
            HeroState.NONE,
            heroesOf(client, "summer-refresh").getValue(first),
            "an asset that is gone is none"
        )
        val uploaded = studioJson.decodeFromString<Asset>(
            client.upload(pngBytes(48, 48, 0xAA5522), "plain.png", uploadMeta(brandId = "larkwell")).bodyAsText()
        )
        choose(uploaded.id)
        assertEquals(HeroState.PHOTO, heroesOf(client, "summer-refresh").getValue(first))
        val generated = app.assets.create(
            AssetDraft("Generated", AssetKind.HERO, "larkwell", fileName = "g.png"),
            inspectImage(pngBytes(64, 64, 0x225588)),
            Provenance(origin = AssetOrigin.GENERATED, provider = "gemini", createdAt = nowIso())
        )
        choose(generated.id)
        assertEquals(HeroState.GENERATED, heroesOf(client, "summer-refresh").getValue(first))
        val standIn = app.assets.create(
            AssetDraft("Stand-in", AssetKind.HERO, "larkwell", fileName = "s.png"),
            inspectImage(pngBytes(64, 64, 0x886622)),
            Provenance(
                origin = AssetOrigin.GENERATED,
                provider = "placeholder",
                createdAt = nowIso(),
                placeholder = true
            )
        )
        choose(standIn.id)
        assertEquals(HeroState.STAND_IN, heroesOf(client, "summer-refresh").getValue(first))
        // A copy of a stand-in, and the same bytes uploaded again, are stand-ins as well (the run's own test).
        val copy = studioJson.decodeFromString<Asset>(client.post("/api/assets/${standIn.id}/duplicate").bodyAsText())
        choose(copy.id)
        assertEquals(HeroState.STAND_IN, heroesOf(client, "summer-refresh").getValue(first), "a copy of a stand-in")
        val again = studioJson.decodeFromString<Asset>(
            client.upload(app.assets.readOriginal(standIn), "again.png", uploadMeta(brandId = "larkwell")).bodyAsText()
        )
        choose(again.id)
        assertEquals(HeroState.STAND_IN, heroesOf(client, "summer-refresh").getValue(first), "the same bytes again")
        // The other product is not moved by any of it.
        assertEquals(
            HeroState.GENERATED,
            heroesOf(client, "summer-refresh").getValue(second),
            "the seeded second picture is a generated one"
        )
        // Every product of the brief is in the map; a product id that is doubled in a draft is there once.
        val doubled = view(
            client
                .postJson("/api/campaigns", campaignJson("hero-doubled").replace("\"id\":\"beta\"", "\"id\":\"alpha\""))
                .bodyAsText()
        )
        assertEquals(mapOf("alpha" to HeroState.NONE), doubled.heroes)
        // The wire says it in words.
        assertTrue(client.getText("/api/campaigns/summer-refresh").contains("\"heroes\":{"), "the field is on the wire")
        assertTrue(client.getText("/api/campaigns/summer-refresh").contains("\"standIn\""))
    }

    // ---- S8, S9: what the counts say

    private fun jsonCounts(text: String) = text.obj().getValue("counts").jsonObject.mapValues { it.value.jsonPrimitive.content.toInt() }

    @Test
    fun `the reviewed count is the creatives whose stored review counts for them as they are now, and says the same in the summary, the view and the matrix`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val c = app.campaigns.require("summer-refresh")
        val keys = app.campaignViews.expectedKeys(c).take(3)
        suspend fun reviewed() = jsonCounts(client.getText("/api/campaigns/${c.id}")).getValue("reviewed")
        suspend fun matrixReviewed() = client
            .getText("/api/campaigns/${c.id}/matrix")
            .obj()
            .getValue("cells")
            .jsonArray
            .count { cell ->
                cell.jsonObject.getValue("exists").jsonPrimitive.content == "true" && cell.jsonObject["worst"] != null
            }

        suspend fun everywhere(expected: Int, note: String) {
            assertEquals(expected, reviewed(), "view: $note")
            assertEquals(expected, matrixReviewed(), "matrix: $note")
            val summary = client
                .getText("/api/campaigns")
                .let { studioJson.decodeFromString<List<CampaignSummary>>(it) }
                .single { it.id == c.id }
            assertEquals(expected, summary.counts.reviewed, "summary: $note")
        }

        everywhere(0, "nothing built")
        keys.forEach { app.documents.write(c.id, it, documentReferencing("ast_k2m9q4x1c8p7")) }
        everywhere(0, "built, not reviewed")
        app.reviews.writeReview(c.id, keys[0], app.reviewOf(c.id, keys[0], Status.PASS))
        everywhere(1, "one pass")
        app.reviews.writeReview(c.id, keys[1], app.reviewOf(c.id, keys[1], Status.BLOCKING))
        everywhere(2, "a blocking review is a review")
        assertEquals(1, jsonCounts(client.getText("/api/campaigns/${c.id}")).getValue("blocking"))
        // Edited since: it no longer counts.
        app.documents.write(
            c.id,
            keys[0],
            documentReferencing("ast_k2m9q4x1c8p7").copy(artboard = documentReferencing("x").artboard.copy(width = 1081))
        )
        everywhere(1, "after an edit")
        // A kit change that moves the seal takes the rest; a meta-only one does not.
        app.reviews.writeReview(c.id, keys[0], app.reviewOf(c.id, keys[0], Status.PASS))
        everywhere(2, "reviewed again")
        val meta = app.brands.readMeta(c.brandId)!!
        app.brands.write(c.brandId, app.brands.readBrand(c.brandId)!!, meta.copy(revision = meta.revision + 1, voice = "Plain"))
        everywhere(2, "after a meta-only change")
        app.brands.write(
            c.brandId,
            app.brands.readBrand(c.brandId)!!,
            meta.copy(revision = meta.revision + 2, sealRevision = meta.seal + 1)
        )
        everywhere(0, "after a sealed change")
    }

    @Test
    fun `failed counts a key that has a recorded failure and no document, and not one that is built or whose document is older than its failure`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val c = app.campaigns.require("summer-refresh")
        val keys = app.campaignViews.expectedKeys(c)
        fun failure(key: DocKey) = LayoutFailure(
            "diagonal",
            key.formatId,
            key.productId,
            key.locale,
            "headline",
            "no room"
        )

        suspend fun check(failed: Int, note: String) {
            assertEquals(failed, jsonCounts(client.getText("/api/campaigns/${c.id}")).getValue("failed"), "view: $note")
            val cells = client.getText("/api/campaigns/${c.id}/matrix").obj().getValue("cells").jsonArray.map { it.jsonObject }
            assertEquals(
                failed,
                cells.count { it.getValue("exists").jsonPrimitive.content != "true" && it["failure"] != null },
                "matrix: $note"
            )
            assertEquals(
                failed,
                studioJson
                    .decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns"))
                    .single { it.id == c.id }
                    .counts.failed,
                "summary: $note"
            )
        }

        check(0, "nothing failed")
        app.documents.setFailure(c.id, keys[0], failure(keys[0]))
        check(1, "a failure and no document")
        app.documents.write(c.id, keys[1], documentReferencing("ast_k2m9q4x1c8p7"))
        app.documents.setFailure(c.id, keys[1], failure(keys[1]))
        check(1, "a failure of a key that has a document (an older one) is not a failed cell")
        app.documents.write(c.id, keys[0], documentReferencing("ast_k2m9q4x1c8p7"))
        check(0, "the key was built")
    }

    // ---- the time a campaign card shows

    private val recordedAt = "2026-12-01T00:00:00Z"

    private fun summaryAt(app: StudioApp, archived: Boolean = false, campaignAt: String = recordedAt): CampaignSummary {
        val c = app.campaigns.require("summer-refresh").copy(updatedAt = campaignAt, archived = archived)
        app.campaigns.write(c)

        return app.campaignViews.summary(c)
    }

    private fun builtKey(app: StudioApp): DocKey {
        val key = app.campaignViews.expectedKeys(app.campaigns.require("summer-refresh")).first()
        app.documents.write("summer-refresh", key, documentReferencing("ast_k2m9q4x1c8p7"))

        return key
    }

    @Test
    fun `a campaign with no creatives shows its own time`() {
        val app = seededApp(dir)

        assertEquals(recordedAt, summaryAt(app).updatedAt)
    }

    @Test
    fun `a creative that is built and never reviewed leaves the campaign's own time`() {
        val app = seededApp(dir)
        builtKey(app)

        assertEquals(recordedAt, summaryAt(app).updatedAt)
    }

    @Test
    fun `a review recorded after every save moves the time to the review`() {
        val app = seededApp(dir)
        val key = builtKey(app)
        app.reviews.writeReview("summer-refresh", key, app.reviewOf("summer-refresh", key, Status.PASS).copy(reviewedAt = "2026-12-06T08:30:00.5Z"))

        assertEquals("2026-12-06T08:30:00.500Z", summaryAt(app).updatedAt)
    }

    @Test
    fun `an approval recorded after the review moves the time to the approval`() {
        val app = seededApp(dir)
        val key = builtKey(app)
        app.reviews.writeReview("summer-refresh", key, app.reviewOf("summer-refresh", key, Status.PASS).copy(reviewedAt = "2026-12-05T10:00:00Z"))
        app.reviews.approve("summer-refresh", app.approvalOf("summer-refresh", key).copy(approvedAt = "2026-12-06T11:00:00Z"))

        assertEquals("2026-12-06T11:00:00Z", summaryAt(app).updatedAt)
    }

    @Test
    fun `an export made after everything else moves the time to the export`() {
        val app = seededApp(dir)
        builtKey(app)
        app.exports.put(ExportRecord("exp_000000000001", "summer-refresh", "2026-12-07T09:00:00Z", ExportFormat.PNG, emptyList(), "a.zip"))

        assertEquals("2026-12-07T09:00:00Z", summaryAt(app).updatedAt)
    }

    @Test
    fun `an export record that cannot be read does not fail the list and leaves the readable exports`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        app.exports.put(ExportRecord("exp_000000000001", "summer-refresh", "2026-12-07T09:00:00Z", ExportFormat.PNG, emptyList(), "a.zip"))
        val damaged = dir.resolve("workspace/campaigns/summer-refresh/exports/exp_000000000002")
        Files.createDirectories(damaged)
        Files.writeString(damaged.resolve("export.json"), "{ not json")
        summaryAt(app)

        val response = client.get("/api/campaigns")
        assertEquals(HttpStatusCode.OK, response.status)
        val list = studioJson.decodeFromString<List<CampaignSummary>>(response.bodyAsText())
        assertEquals("2026-12-07T09:00:00Z", list.first { it.id == "summer-refresh" }.updatedAt)
    }

    @Test
    fun `the list is ordered by the time its cards show, newest first`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        app.campaigns.write(app.campaigns.require("migasol-golden-mornings").copy(updatedAt = "2026-12-03T00:00:00Z"))
        app.exports.put(ExportRecord("exp_000000000001", "summer-refresh", "2026-12-07T09:00:00Z", ExportFormat.PNG, emptyList(), "a.zip"))
        summaryAt(app)

        val list = studioJson.decodeFromString<List<CampaignSummary>>(client.getText("/api/campaigns"))
        assertEquals(listOf("summer-refresh", "migasol-golden-mornings"), list.map { it.id }.filter { it in setOf("summer-refresh", "migasol-golden-mornings") })
    }

    @Test
    fun `a campaign change later than every creative keeps the campaign's time`() {
        val app = seededApp(dir)
        val key = builtKey(app)
        app.reviews.writeReview("summer-refresh", key, app.reviewOf("summer-refresh", key, Status.PASS).copy(reviewedAt = "2026-12-05T10:00:00Z"))

        assertEquals("2026-12-09T00:00:00Z", summaryAt(app, campaignAt = "2026-12-09T00:00:00Z").updatedAt)
    }

    @Test
    fun `an archived campaign shows the same times as any other`() {
        val app = seededApp(dir)

        assertEquals(recordedAt, summaryAt(app, archived = true).updatedAt)
        val key = builtKey(app)
        app.reviews.writeReview("summer-refresh", key, app.reviewOf("summer-refresh", key, Status.PASS).copy(reviewedAt = "2026-12-05T10:00:00Z"))
        assertEquals("2026-12-05T10:00:00Z", summaryAt(app, archived = true).updatedAt)
        assertEquals("2026-12-09T00:00:00Z", summaryAt(app, archived = true, campaignAt = "2026-12-09T00:00:00Z").updatedAt)
    }
}
