package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.decodePng
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.with
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class ExporterTest {
    @TempDir
    lateinit var dir: Path

    private val en = "hot-cake-mix/social-square/en"
    private val leaderboard = "hot-cake-mix/leaderboard/es-MX"
    private val exports = "/api/campaigns/$GOLDEN/exports"
    private val unbuilt = "hot-cake-mix/story/es-MX" // a creative of the campaign that was never built

    private fun body(selection: String, keys: List<String>? = null, format: String? = null): String = JsonObject(
        buildMap {
            put("selection", JsonPrimitive(selection))

            if (keys != null)
                put("keys", JsonArray(keys.map { JsonPrimitive(it) }))

            if (format != null)
                put("format", JsonPrimitive(format))
        }
    ).toString()

    /** Starts an export, waits for its job to end and returns the job as stored. */
    private suspend fun HttpClient.exportAndWait(app: StudioApp, body: String, campaign: String = GOLDEN): JsonObject {
        val started = postJson("/api/campaigns/$campaign/exports", body)
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val jobId = started.bodyAsText().obj().str("jobId")
        withTimeout(120.seconds) {
            while (app.jobRunner.find(jobId)?.status?.let { it == JobStatus.QUEUED || it == JobStatus.RUNNING } != false)
                delay(20.milliseconds)
        }
        return getJson("/api/jobs/$jobId")
    }

    private fun entries(zip: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            generateSequence { z.nextEntry }.forEach { put(it.name, z.readBytes()) }
        }
    }

    /** [revision] is the creative's revision when approved; any other number makes an approval of an older revision. */
    private fun approve(app: StudioApp, key: String, revision: Long? = null) = app.reviews.approve(
        GOLDEN,
        app.approvalOf(GOLDEN, DocKey.parse(key)!!, revision)
    )
    private fun review(app: StudioApp, key: String, revision: Long?, worst: Status, outcomes: List<CheckOutcome>) =
        app.reviews.writeReview(
            GOLDEN,
            DocKey.parse(key)!!,
            app.reviewOf(GOLDEN, DocKey.parse(key)!!, worst, outcomes, revision)
        )

    @Test
    fun `files are named as the export rule says, the ZIP holds exactly the record's items and a manifest, and the job ends with the exportId`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, en, leaderboard))
        val job = client.exportAndWait(app, body("all", format = "png"))
        assertEquals("succeeded", job.str("status"))
        val exportId = job.getValue("result").jsonObject.str("exportId")
        assertTrue(Regex("exp_[a-z0-9]{12}").matches(exportId))
        val types = job.getValue("events").jsonArray.map { it.jsonObject.str("type") }
        assertEquals(3, types.count { it == "creativeDone" }, "one event per creative written: $types")
        assertEquals("finished", types.last())
        val done = job
            .getValue("events")
            .jsonArray
            .map { it.jsonObject }
            .first { it.str("type") == "creativeDone" }
            .getValue("data")
            .jsonObject
        assertEquals(setOf("key", "file", "revision", "bytes", "index", "total"), done.keys)

        val record = client.getJson("$exports/$exportId")
        assertEquals("png", record.str("format"))
        assertEquals("$GOLDEN-$exportId.zip", record.str("zip"))
        val items = record.getValue("items").jsonArray.map { it.jsonObject }
        assertEquals(setOf(SQUARE_ES, en, leaderboard), items.map { it.str("key") }.toSet())
        val square = items.first { it.str("key") == SQUARE_ES }
        assertEquals("hot-cake-mix/1x1/${GOLDEN}_hot-cake-mix_social-square_1080x1080_es-MX.png", square.str("file"))
        assertEquals(
            "hot-cake-mix/16x9/${GOLDEN}_hot-cake-mix_leaderboard_728x90_es-MX.png",
            items.first { it.str("key") == leaderboard }.str("file")
        )
        assertEquals(1L, square.long("revision"))
        assertEquals("notChecked", square.str("worst"))

        val (response, zip) = client.getBytes("$exports/$exportId/zip")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("application/zip", response.headers["Content-Type"])
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])
        assertEquals("attachment; filename=$GOLDEN-$exportId.zip", response.headers["Content-Disposition"])
        val files = entries(zip)
        assertEquals(
            items.map { it.str("file") }.toSet() + "manifest.json",
            files.keys,
            "the ZIP's entries equal the record's items"
        )
        items.forEach { item ->
            assertEquals(item.long("bytes"), files.getValue(item.str("file")).size.toLong())
        }
        val image = decodePng(files.getValue(square.str("file")))
        assertEquals(1080, image.width); assertEquals(1080, image.height)
        assertEquals(255, image.getRGB(0, 0) ushr 24, "a template document draws its own background, so the PNG is opaque")
        // The images are written with the default compression: smaller than the fast setting the sprites use.
        val fast = client.getBytes("/api/campaigns/$GOLDEN/documents/$SQUARE_ES/render.png").second
        assertTrue(
            files.getValue(square.str("file")).size < fast.size,
            "export ${files.getValue(square.str("file")).size} bytes against sprite setting ${fast.size}"
        )

        val list = client.get(exports).bodyAsText().let { studioJson
            .parseToJsonElement(it)
            .jsonArray }
        assertEquals(listOf(exportId), list.map { it.jsonObject.str("id") })
        // On disk: the folder holds one folder per product, the manifest, the ZIP and export.json, and nothing else;
        // the files sit as <product>/<ratio>/<file>.
        val folder = app.workspace.exportDir(GOLDEN, exportId)
        assertEquals(
            items.map { it.str("file").substringBefore('/') }.toSet() + setOf("manifest.json", "$GOLDEN-$exportId.zip", "export.json"),
            withContext(Dispatchers.IO) { Files.list(folder).use { s -> s.map { it.fileName.toString() }.toList().toSet() } }
        )
        val onDisk = withContext(Dispatchers.IO) {
            Files.walk(folder).use { s -> s
                .filter { Files.isRegularFile(it) }
                .map { folder.relativize(it).joinToString("/") }
                .toList()
                .toSet() }
        }
        assertEquals(
            items.map { it.str("file") }.toSet() + setOf("manifest.json", "$GOLDEN-$exportId.zip", "export.json"),
            onDisk
        )
        assertTrue(items.all { it.str("file").split('/').size == 3 }, "every file is <product>/<ratio>/<name>")
        assertEquals(
            setOf("manifest.json"),
            files.keys.filter { '/' !in it }.toSet(),
            "only the manifest is at the root of the ZIP"
        )
        val manifest = withContext(Dispatchers.IO) { Files.readString(folder.resolve("manifest.json")) }.obj()
        assertEquals(
            items.map { it.str("file") },
            manifest.getValue("items").jsonArray.map { it.jsonObject.str("file") },
            "the manifest lists the relative paths"
        )
        // A second export lists first.
        val second = client
            .exportAndWait(app, body("keys", listOf(en), "png"))
            .getValue("result")
            .jsonObject
            .str("exportId")
        assertEquals(
            listOf(second, exportId),
            client
                .get(exports)
                .bodyAsText()
                .let { studioJson.parseToJsonElement(it).jsonArray }
                .map { it.jsonObject.str("id") }
        )
    }

    @Test
    fun `the manifest lists a review's outcomes for that revision, or says not reviewed, and gives the hero's provenance`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, en, leaderboard))
        review(
            app,
            SQUARE_ES,
            null,
            Status.WARNING,
            listOf(CheckOutcome("contrast", Status.WARNING, "Make the headline darker.", "headline", "3.1", "4.5"))
        )
        // a review of an older revision
        review(app, en, 7, Status.BLOCKING, listOf(CheckOutcome("legal", Status.BLOCKING, "Old finding.")))
        approve(app, SQUARE_ES)
        val job = client.exportAndWait(app, body("keys", listOf(SQUARE_ES, en, leaderboard, unbuilt)))
        val exportId = job.getValue("result").jsonObject.str("exportId")
        val manifest = entries(client.getBytes("$exports/$exportId/zip").second)
            .getValue("manifest.json")
            .decodeToString()
            .obj()
        val items = manifest.getValue("items").jsonArray.map { it.jsonObject }.associateBy { it.str("key") }

        val reviewed = items.getValue(SQUARE_ES)
        assertEquals("reviewed", reviewed.str("review"))
        assertEquals("warning", reviewed.str("worst"))
        assertEquals(true, reviewed.getValue("approved").jsonPrimitive.content.toBoolean())
        val outcome = reviewed.getValue("outcomes").jsonArray.single().jsonObject
        assertEquals("contrast", outcome.str("check")); assertEquals("headline", outcome.str("layerId"))

        for (key in listOf(en, leaderboard)) {
            val item = items.getValue(key)
            assertEquals("not reviewed", item.str("review"), key)
            assertEquals("notChecked", item.str("worst"))
            assertNull(item["outcomes"], "a review of another revision is not this creative's review")
            assertEquals(false, item.getValue("approved").jsonPrimitive.content.toBoolean())
        }

        val heroAsset = client
            .getJson("/api/campaigns/$GOLDEN/documents/$SQUARE_ES")
            .document()
            .layer("hero")
            .str("asset")
        val hero = reviewed.getValue("hero").jsonObject
        assertEquals(heroAsset, hero.str("assetId"))
        assertEquals("seeded", hero.getValue("provenance").jsonObject.str("origin"))
        assertTrue(hero.str("sha256").isNotEmpty())
        // The key with no creative is in the record as skipped, with the reason, and in the manifest too.
        val record = client.getJson("$exports/$exportId")
        val skipped = record.getValue("skipped").jsonArray.single().jsonObject
        assertEquals(unbuilt, skipped.str("key"))
        assertTrue(skipped.str("reason").contains("does not exist"))
        assertEquals(skipped, manifest.getValue("skipped").jsonArray.single().jsonObject)
        assertEquals(3, record.getValue("items").jsonArray.size)
        assertTrue(
            job.getValue("events").jsonArray.any { it.jsonObject.str("type") == "warning" },
            "and the job said so while it ran"
        )
    }

    @Test
    fun `approved takes only keys approved at their current revision, and 400 says so when there are none`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, en, leaderboard))
        val nothing = assertError(client.postJson(exports, body("approved")), HttpStatusCode.BadRequest, "bad_request")
        assertTrue(nothing.toString().contains("approved"), nothing.toString())
        approve(app, SQUARE_ES); approve(app, en); approve(app, leaderboard)
        // The square is edited after it was approved: its approval is stale and does not count.
        val view = client.getJson("/api/campaigns/$GOLDEN/documents/$SQUARE_ES")
        assertEquals(
            HttpStatusCode.OK,
            client.save(
                "/api/campaigns/$GOLDEN/documents/$SQUARE_ES",
                view,
                view.document().changingLayer("headline") { it.with("text" to JsonPrimitive("Another headline")) }
            ).status
        )
        assertEquals(2L, client.getJson("/api/campaigns/$GOLDEN/documents/$SQUARE_ES").document().long("revision"))
        val job = client.exportAndWait(app, body("approved", format = "jpeg"))
        val exportId = job.getValue("result").jsonObject.str("exportId")
        val record = client.getJson("$exports/$exportId")
        assertEquals("jpeg", record.str("format"))
        assertEquals(setOf(en, leaderboard), record.getValue("items").jsonArray.map { it.jsonObject.str("key") }.toSet())
        assertTrue(record.getValue("items").jsonArray.all { it.jsonObject.getValue("approved").jsonPrimitive.content == "true" })
        assertTrue(record.getValue("skipped").jsonArray.isEmpty())
        // Only the stale approval left: nothing to export.
        app.reviews.removeApproval(GOLDEN, en); app.reviews.removeApproval(GOLDEN, leaderboard)
        assertError(client.postJson(exports, body("approved")), HttpStatusCode.BadRequest, "bad_request")
        // JPEG files: .jpg, a JPEG, flattened (no alpha).
        val files = entries(client.getBytes("$exports/$exportId/zip").second)
        val jpg = record
            .getValue("items")
            .jsonArray
            .map { it.jsonObject.str("file") }
            .onEach { assertTrue(it.endsWith(".jpg"), it) }
            .first()
        assertEquals(listOf(0xFF.toByte(), 0xD8.toByte()), files.getValue(jpg).take(2))
        assertEquals(false, decodePng(files.getValue(jpg)).colorModel.hasAlpha())
    }

    @Test
    fun `a document with no background is exported transparent as a PNG and on white as a JPEG`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val view = client.getJson("/api/campaigns/$GOLDEN/documents/$SQUARE_ES")
        val bareDoc = view.document().changingLayer("background") { it.with("visible" to JsonPrimitive(false)) }
        assertEquals(HttpStatusCode.OK, client.save("/api/campaigns/$GOLDEN/documents/$SQUARE_ES", view, bareDoc).status)

        for ((format, expectAlpha) in listOf("png" to 0, "jpeg" to 255)) {
            val exportId = client
                .exportAndWait(app, body("keys", listOf(SQUARE_ES), format))
                .getValue("result")
                .jsonObject
                .str("exportId")
            val files = entries(client.getBytes("$exports/$exportId/zip").second)
            val image = decodePng(files.entries.first { it.key != "manifest.json" }.value)
            assertEquals(expectAlpha, image.getRGB(0, 0) ushr 24, format)

            if (format == "jpeg")
                assertEquals(0xFFFFFF, image.getRGB(0, 0) and 0xFFFFFF, "flattened on white")
        }
    }

    @Test
    fun `bad requests are 400 and unknown things are 404`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        // no creatives yet
        assertError(client.postJson(exports, body("all")), HttpStatusCode.BadRequest, "bad_request")
        client.build(GOLDEN, listOf(SQUARE_ES))

        for (bad in listOf(
            body("keys"),
            body("keys", emptyList()),
            body("keys", listOf("not-a-key")),
            body("keys", listOf("a/b/c/d")),
            body("keys", listOf("../x/y/en")),
            body("keys", listOf(unbuilt)),                              // none of them exists
            body("all", listOf(SQUARE_ES)), body("some"), body("all", format = "gif"), "{}", "not json"
        ))
            assertError(client.postJson(exports, bad), HttpStatusCode.BadRequest, "bad_request")

        // A locale the campaign does not have is a 404 in the build route's words, whatever the case it was written in.
        val noLocale = assertError(
            client.postJson(exports, body("keys", listOf("hot-cake-mix/story/fr-CA"))),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertEquals("This campaign has no \"fr-CA\" version.", noLocale.getValue("message").jsonPrimitive.content)
        assertError(
            client.postJson("/api/campaigns/no-such/exports", body("all")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(client.postJson("/api/campaigns/NO/exports", body("all")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("$exports/exp_aaaaaaaaaaaa"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("$exports/exp_aaaaaaaaaaaa/zip"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("$exports/..%2Fx/zip"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("$exports/not-an-id"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/campaigns/no-such/exports"), HttpStatusCode.NotFound, "not_found")
        assertEquals("[]", client.get(exports).bodyAsText())
        assertEquals(emptyList(), app.jobs.forCampaign(GOLDEN), "a refused request starts no job")
    }

    @Test
    fun `a cancelled export ends CANCELLED and leaves no ZIP and no folder`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build("summer-refresh", null).status)
        val started = client.postJson("/api/campaigns/summer-refresh/exports", body("all"))
        assertEquals(HttpStatusCode.Accepted, started.status)
        val jobId = started.bodyAsText().obj().str("jobId")
        withTimeout(60.seconds) {
            while (app.jobRunner.find(jobId)!!.events.none { it.type == "creativeDone" })
                delay(5.milliseconds)
        }
        val cancelled = client.postJson("/api/jobs/$jobId/cancel", "")
        assertEquals(HttpStatusCode.OK, cancelled.status, cancelled.bodyAsText())
        val job = client.getJson("/api/jobs/$jobId")
        assertEquals("cancelled", job.str("status"))
        assertNull(job["result"])
        val done = job.getValue("events").jsonArray.count { it.jsonObject.str("type") == "creativeDone" }
        assertTrue(done in 1..59, "stopped between creatives after $done of 60")
        assertEquals("[]", client.get("/api/campaigns/summer-refresh/exports").bodyAsText())
        val folder = app.workspace.resolve("campaigns", "summer-refresh", "exports")
        val left = withContext(Dispatchers.IO) { if (Files.isDirectory(folder)) Files.walk(folder).use { s -> s.filter { Files.isRegularFile(it) }.map { it.fileName.toString() }.toList() } else emptyList() }
        assertEquals(emptyList(), left, "no image, ZIP, manifest or record is left behind")
        assertTrue(
            withContext(Dispatchers.IO) { !Files.isDirectory(folder) || Files.walk(folder).use { s -> s.noneMatch { it != folder } } },
            "no product or ratio folder is left behind"
        )
    }
}
