package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.store.SavePause
import io.github.clacy44.creative.studio.brand.store.changedKit
import io.github.clacy44.creative.studio.brand.store.pausableApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** S11 and S12: what an export reads, what it leaves behind, and what it says while it runs. */
@Tag("slow")
class ExportHardeningTest {
    @TempDir
    lateinit var dir: Path

    private val en = DocKey("hot-cake-mix", "social-square", "en")
    private val es = DocKey("hot-cake-mix", "social-square", "es-MX")
    private val exports = "/api/campaigns/$GOLDEN/exports"

    @Test
    fun `the export job says it is exporting, not drawing, and writes its manifest in one piece`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, "hot-cake-mix/social-square/en", "hot-cake-mix/leaderboard/es-MX"))
        val started = client.postJson(exports, "{\"selection\":\"all\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        val messages = job.events.map { it.message }
        assertTrue("Exporting 3 creatives." in messages, messages.toString())
        assertTrue(messages.none { it.startsWith("Drawing") }, messages.toString())
        val dir = app.workspace.exportDir(GOLDEN, job.result!!.str("exportId"))
        val names = withContext(Dispatchers.IO) { Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() } }
        assertTrue("manifest.json" in names && "export.json" in names, names.toString())
        assertTrue(
            names.none { it.endsWith(".tmp") || it.contains("tmp") },
            "no temporary file is left beside the manifest: $names"
        )
        assertEquals(3, withContext(Dispatchers.IO) { Files.readString(dir.resolve("manifest.json")) }.obj().getValue("items").jsonArray.size)
    }

    @Test
    fun `approvals are read under the campaign lock when each creative is written, not once before the job starts`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, "hot-cake-mix/social-square/en"))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, es))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, en))

        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = CoroutineScope(Dispatchers.Default).launch {
            app.workspace.withCampaignLock(GOLDEN) { held.complete(Unit); release.await() }
        }
        held.await()
        val started = client.postJson(exports, "{\"selection\":\"approved\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        delay(300.milliseconds)
        // withdrawn after the request was accepted, while the export waits for the lock
        app.reviews.removeApproval(GOLDEN, en.toString())
        release.complete(Unit)
        holder.join()
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        val record = client.getJson("$exports/${job.result!!.str("exportId")}")
        assertEquals(listOf(es.toString()), record.getValue("items").jsonArray.map { it.jsonObject.str("key") })
        assertEquals(listOf(en.toString()), record.getValue("skipped").jsonArray.map { it.jsonObject.str("key") })
        assertTrue(record.getValue("skipped").jsonArray.single().jsonObject.str("reason").contains("approval"))
    }

    @Test
    fun `an export folder with no record, left by a restart, is removed at start and the finished ones stay`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val done = app.awaitJob(client.postJson(exports, "{\"selection\":\"all\"}").bodyAsText().obj().str("jobId"))
        val kept = app.workspace.exportDir(GOLDEN, done.result!!.str("exportId"))
        val unfinished = app.workspace.exportDir(GOLDEN, "exp_aaaaaaaaaaaa")
        withContext(Dispatchers.IO) {
            Files.createDirectories(unfinished)
            Files.writeString(unfinished.resolve("half-written.png"), "x")
        }
        assertEquals(listOf("$GOLDEN/exp_aaaaaaaaaaaa"), app.exports.removeIncomplete())
        assertFalse(Files.exists(unfinished))
        assertTrue(Files.isRegularFile(kept.resolve("export.json")))
        // And a new start does it by itself.
        withContext(Dispatchers.IO) {
            Files.createDirectories(unfinished)
            Files.writeString(unfinished.resolve("half-written.png"), "x")
        }
        realApp(dir)
        assertFalse(Files.exists(unfinished), "starting the studio removed it")
        assertTrue(Files.isRegularFile(kept.resolve("export.json")))
    }

    @Test
    fun `a brand kit saved between the check of a creative and its drawing is not drawn with, and the manifest says which kit was`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, es))
        val before = app.brands.readMeta("migasol")!!.revision
        app.exporter.beforeDrawing = {
            val meta = app.brands.readMeta("migasol")!!
            app.brands.write(
                "migasol",
                app.brands.readBrand("migasol")!!,
                meta.copy(revision = meta.revision + 1, sealRevision = meta.seal + 1)
            )
        }
        val job = app.awaitJob(client.postJson(exports, "{\"selection\":\"approved\"}").bodyAsText().obj().str("jobId"))
        app.exporter.beforeDrawing = {}
        assertEquals(before + 1, app.brands.readMeta("migasol")!!.revision, "the brand kit did move during the export")
        val manifest = withContext(Dispatchers.IO) { Files.readString(app.workspace.exportDir(GOLDEN, job.result!!.str("exportId")).resolve("manifest.json")) }
            .obj()
        val item = manifest.getValue("items").jsonArray.single().jsonObject
        assertEquals("true", item.getValue("approved").toString())
        assertEquals(
            before,
            item.getValue("brandRevision").toString().toLong(),
            "approved, and drawn with the kit that approval covers"
        )
        // Exporting everything now says the creative is not approved: the approval is for the older kit.
        val all = app.awaitJob(client.postJson(exports, "{\"selection\":\"all\"}").bodyAsText().obj().str("jobId"))
        val now = withContext(Dispatchers.IO) { Files.readString(app.workspace.exportDir(GOLDEN, all.result!!.str("exportId")).resolve("manifest.json")) }
            .obj()
            .getValue("items")
            .jsonArray
            .single()
            .jsonObject
        assertEquals("false", now.getValue("approved").toString())
        assertEquals(before + 1, now.getValue("brandRevision").toString().toLong())
    }

    @Test
    fun `an export that asks for the brand kit while a save of it is between its two writes ends drawn with the old kit, or not approved, never approved and drawn with the new one`() = testApplication {
        val pause = SavePause()
        val app = pausableApp(dir, pause)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, es))
        val before = app.brands.readMeta("migasol")!!.revision

        suspend fun exportAll(): Pair<JsonObject, ByteArray> {
            val job = app.awaitJob(client.postJson(exports, "{\"selection\":\"all\"}").bodyAsText().obj().str("jobId"))
            val folder = app.workspace.exportDir(GOLDEN, job.result!!.str("exportId"))
            return withContext(Dispatchers.IO) {
                val item = Files
                    .readString(folder.resolve("manifest.json"))
                    .obj()
                    .getValue("items")
                    .jsonArray
                    .single()
                    .jsonObject
                item to Files.readAllBytes(folder.resolve(item.str("file")))
            }
        }

        val (baselineItem, baseline) = exportAll()
        assertEquals("true", baselineItem.getValue("approved").toString())
        app.renderContexts.invalidate("migasol") // a cache miss at that instant, as after every save
        val (brand, meta) = changedKit(app.brands.readBrand("migasol")!!, app.brands.readMeta("migasol")!!)

        pause.armed = true
        val saving = CoroutineScope(Dispatchers.IO).launch { app.brands.write("migasol", brand, meta) }
        withContext(Dispatchers.IO) { assertTrue(pause.entered.await(30, TimeUnit.SECONDS)) }
        val started = client.postJson(exports, "{\"selection\":\"all\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        delay(500.milliseconds) // the export reaches the brand kit while the save is half done
        pause.release.countDown()
        saving.join()
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        val folder = app.workspace.exportDir(GOLDEN, job.result!!.str("exportId"))
        val item = withContext(Dispatchers.IO) { Files.readString(folder.resolve("manifest.json")) }
            .obj()
            .getValue("items")
            .jsonArray
            .single()
            .jsonObject
        val bytes = withContext(Dispatchers.IO) { Files.readAllBytes(folder.resolve(item.str("file"))) }
        val revision = item.getValue("brandRevision").toString().toLong()
        if (item.getValue("approved").toString() == "true") {
            assertEquals(before, revision, "an approval counts only for the kit it covers")
            assertTrue(bytes.contentEquals(baseline), "counted as approved, so drawn with the old kit")
        } else {
            assertEquals(before + 1, revision)
        }
        // The control: the new kit does draw a different picture, so the check above can tell the two apart.
        app.renderContexts.invalidate("migasol")
        assertFalse(exportAll().second.contentEquals(baseline), "the new kit is drawn differently from the old one")
    }
}
