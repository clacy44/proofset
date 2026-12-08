package io.github.clacy44.creative.studio.store

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.model.BrandView
import io.github.clacy44.creative.studio.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.run.awaitJob
import io.github.clacy44.creative.studio.run.seedProduction
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

private const val PREFIX = "proofset"
private const val ARN = "arn:aws:iam::123456789012:user/demo"
private const val ACCOUNT = "123456789012"
private const val REQUEST_ID = "4442587FB7D0A2F9"

private val offline = ObjectStoreException(StoreProblem.OFFLINE, "AWS cannot be reached. Check the network connection and try again.")

/** The studio over an in-memory bucket: every file of the workspace must have an identical object, and the bucket must hold nothing else. */
class S3ParityTest {
    @TempDir
    lateinit var dir: Path

    private val bucket = MemoryObjectStore()

    /** The studio as it starts with a bucket: the workspace is opened by [openWorkspace] from the settings, and its folder is the working copy beside [folder]. */
    private fun appOn(folder: String): StudioApp {
        val root = dir.resolve(folder)
        val ws = openWorkspace(root, mapOf(S3_BUCKET_SETTING to "my-bucket", S3_PREFIX_SETTING to PREFIX), openStore = { bucket })
        return StudioApp(StudioConfig(root, DEFAULT_PORT, null, examplesFolder), emptyMap(), workspace = ws)
    }

    /** The first start as openStudio does it: the examples are seeded through the stores, with the seed production. */
    private fun firstStart(app: StudioApp) = runBlocking { seedIfNeeded(app) { campaigns -> seedProduction(app, campaigns) } }

    private fun filesUnder(root: Path): Map<String, ByteArray> =
        Files.walk(root).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { root.relativize(it).joinToString("/") { n -> n.toString() } to Files.readAllBytes(it) }

    private fun objects(): Map<String, ByteArray> = bucket.keys.associate { it to bucket.bytes(it)!! }

    private fun assertParity(app: StudioApp, what: String) {
        val files = filesUnder(app.workspace.root)
        val held = objects()
        assertTrue(held.keys.all { it.startsWith("$PREFIX/") }, "$what: the bucket holds only keys under the prefix: ${held.keys.filterNot { it.startsWith("$PREFIX/") }}")
        val inBucket = held.mapKeys { it.key.removePrefix("$PREFIX/") }
        assertEquals(files.keys.sorted(), inBucket.keys.sorted(), "$what: the same set of files and objects")
        files.forEach { (key, bytes) -> assertContentEquals(inBucket.getValue(key), bytes, "$what: $key is identical") }
    }

    private suspend fun HttpClient.produceKeyless(app: StudioApp) {
        val started = postJson("/api/campaigns/$GOLDEN/produce", "{\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
    }

    @Test
    fun `every file of the workspace has an identical object after a first start and the changes of a session, and the bucket holds nothing else`() = testApplication {
        val app = appOn("w1")
        bucket.delayMs = 3
        firstStart(app)
        assertTrue(bucket.mostAtOnce in 2..8, "the seed production's documents are sent a few at a time: ${bucket.mostAtOnce} at once")
        bucket.delayMs = 0
        assertParity(app, "after the first start")
        assertTrue(bucket.keys.any { it.startsWith("$PREFIX/assets/") && it.endsWith("/original.png") }, "the pictures are in the bucket")
        assertTrue(bucket.keys.any { it.startsWith("$PREFIX/jobs/") }, "the seed production's jobs are in the bucket")
        application { studioModule(app) }

        client.produceKeyless(app)
        assertParity(app, "after a production")
        assertTrue(bucket.keys.none { it.contains("/runs/") }, "a production's own files are not written")

        val view = client.builtSquare()
        val edited = client.save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withText("text", "A new headline") })
        assertEquals(HttpStatusCode.OK, edited.status, edited.bodyAsText())
        assertParity(app, "after an edit of a creative")

        val brand = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
        val saved = client.putJson("/api/brands/larkwell", studioJson.encodeToString(UpdateBrandRequest(brand.meta.revision, brand.brand.copy(imageStyle = brand.brand.imageStyle + " Slightly warmer."), brand.meta)))
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        assertParity(app, "after a brand kit save")

        val uploaded = client.upload(pngBytes(300, 200, 0x445566), "new-picture.png", uploadMeta(brandId = "larkwell", kind = "lifestyle"))
        assertEquals(HttpStatusCode.Created, uploaded.status, uploaded.bodyAsText())
        assertParity(app, "after a picture upload")
        val assetId = uploaded.bodyAsText().obj().str("id")
        assertTrue(bucket.keys.containsAll(listOf("$PREFIX/assets/$assetId/original.png", "$PREFIX/assets/$assetId/thumb.jpg", "$PREFIX/assets/$assetId/asset.json")))

        val deleted = client.delete("/api/campaigns/summer-refresh")
        assertEquals(HttpStatusCode.NoContent, deleted.status, deleted.bodyAsText())
        assertTrue(bucket.keys.none { it.startsWith("$PREFIX/campaigns/summer-refresh/") }, "the deleted campaign's objects are gone")
        assertParity(app, "after a campaign delete")

        client.build(GOLDEN, listOf(SQUARE_ES, "hot-cake-mix/leaderboard/es-MX"))
        val started = client.postJson("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"all\",\"format\":\"png\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val exportId = job.result!!.getValue("exportId").toString().trim('"')
        val exported = bucket.keys.filter { it.startsWith("$PREFIX/campaigns/$GOLDEN/exports/$exportId/") }
        assertTrue(exported.any { it.endsWith(".zip") } && exported.any { it.endsWith("export.json") } && exported.any { it.endsWith("manifest.json") } && exported.count { it.endsWith(".png") } >= 2, exported.toString())
        assertParity(app, "after an export")
    }

    @Test
    fun `a start with an empty folder and that bucket rebuilds a workspace whose files are identical`() = testApplication {
        val first = appOn("w1")
        firstStart(first)
        application { studioModule(first) }
        client.produceKeyless(first)
        val kept = filesUnder(first.workspace.root)

        val second = appOn("w2")
        assertFalse(willSeed(second.workspace), "a workspace that finished its first start is not seeded again")
        val rebuilt = filesUnder(second.workspace.root)
        assertEquals(kept.keys.sorted(), rebuilt.keys.sorted())
        kept.forEach { (key, bytes) -> assertContentEquals(bytes, rebuilt.getValue(key), "$key is identical") }
        assertEquals(first.campaigns.ids(), second.campaigns.ids())
        assertEquals(first.assets.all().map { it.id }.sorted(), second.assets.all().map { it.id }.sorted())
        assertEquals(first.documents.keys(GOLDEN), second.documents.keys(GOLDEN))
        assertEquals(first.storageLocation, second.storageLocation)
        // A start on the same folder again changes nothing and fetches nothing that matches.
        bucket.calls.clear()
        val third = appOn("w2")
        assertEquals(second.workspace.root, third.workspace.root, "the same bucket and prefix make the same working copy")
        assertEquals(emptyList(), bucket.calls.filter { it.startsWith("get ") }, "nothing that matches is fetched again")
        assertParity(third, "after a second start")
    }

    @Test
    fun `a save that the bucket refuses fails with the worded reason as 503, and the file and the revision on disk are as they were`() = testApplication {
        val app = appOn("w1")
        firstStart(app)
        application { studioModule(app) }
        val view = client.builtSquare()
        val before = Files.readAllBytes(app.workspace.documentFile(GOLDEN, "hot-cake-mix", "social-square", "es-MX"))
        val filesBefore = filesUnder(app.workspace.root)
        bucket.refusing = { operation, _ -> if (operation == "put") offline else null }
        val refused = client.save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withText("text", "Never saved") })
        assertEquals(HttpStatusCode.ServiceUnavailable, refused.status)
        val error = refused.bodyAsText().obj()["error"]!!.jsonObject
        assertEquals("storage_unavailable", error.str("code"))
        assertEquals(offline.message, error.str("message"))
        assertContentEquals(before, Files.readAllBytes(app.workspace.documentFile(GOLDEN, "hot-cake-mix", "social-square", "es-MX")))
        val filesAfter = filesUnder(app.workspace.root)
        assertEquals(filesBefore.keys.sorted(), filesAfter.keys.sorted(), "no file was added, not even a temporary one")
        bucket.refusing = { _, _ -> null }
        val retried = client.save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withText("text", "Saved now") })
        assertEquals(HttpStatusCode.OK, retried.status, retried.bodyAsText())
        assertParity(app, "after the retry")
    }

    @Test
    fun `nothing of an AWS error that names an account reaches an answer, a job event or the job's error`() = testApplication {
        val app = appOn("w1")
        firstStart(app)
        application { studioModule(app) }
        val leaky = ObjectStoreException(StoreProblem.OTHER, "Denied for $ARN in account $ACCOUNT (Request ID: $REQUEST_ID)")
        client.build(GOLDEN, listOf(SQUARE_ES))
        val view = client.builtSquare()
        bucket.refusing = { operation, _ -> if (operation == "put") leaky else null }
        val answer = client.save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withText("text", "x") }).bodyAsText()
        assertContains(answer, "storage_unavailable")
        listOf(ARN, ACCOUNT, REQUEST_ID, "arn:aws").forEach { assertFalse(it in answer, "'$it' in the answer: $answer") }
        // A job that cannot even be recorded is refused with the reason, and nothing of the AWS text is in the answer.
        val refusedStart = client.postJson("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"all\",\"format\":\"png\"}")
        assertEquals(HttpStatusCode.ServiceUnavailable, refusedStart.status)
        val text = refusedStart.bodyAsText()
        listOf(ARN, ACCOUNT, REQUEST_ID).forEach { assertFalse(it in text, "'$it' in: $text") }
        // A job that is recorded and then cannot save its pictures fails, and its error and events carry the scrubbed text only.
        bucket.refusing = { operation, key -> if (operation == "put" && key.contains("/exports/")) leaky else null }
        val running = client.postJson("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"all\",\"format\":\"png\"}")
        assertEquals(HttpStatusCode.Accepted, running.status, running.bodyAsText())
        val job = app.awaitJob(running.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(job.error.orEmpty().isNotBlank(), "the job says why it failed")
        val seen = job.error.orEmpty() + job.events.joinToString("\n") { it.message + it.data }
        listOf(ARN, ACCOUNT, REQUEST_ID).forEach { assertFalse(it in seen, "'$it' in the job: $seen") }
        assertTrue(bucket.keys.none { it.startsWith("$PREFIX/campaigns/$GOLDEN/exports/") }, "the failed export left no object: ${bucket.keys.filter { "/exports/" in it }}")
        val exportsFolder = app.workspace.resolve("campaigns", GOLDEN, "exports")
        assertEquals(emptyList(), if (Files.isDirectory(exportsFolder)) filesUnder(exportsFolder).keys.toList() else emptyList<String>(), "and no file on disk")
        assertEquals(app.scrubPaths(leaky.message!!), app.scrubPaths(app.scrubPaths(leaky.message!!)), "the scrub is stable")
        assertFalse(ARN in app.scrubPaths(leaky.message!!) || ACCOUNT in app.scrubPaths(leaky.message!!) || REQUEST_ID in app.scrubPaths(leaky.message!!))
    }

    @Test
    fun `a put that fails during the seed stops the start with a StorageStartException that names the location and says why, and the studio is not made`() {
        val app = appOn("w1")
        bucket.refusing = { operation, key -> if (operation == "put" && key.startsWith("$PREFIX/brands/")) offline else null }
        val e = assertFailsWith<StorageStartException> { runBlocking { seedIfNeeded(app) } }
        assertContains(e.message.orEmpty(), "s3://test-bucket/proofset could not be written during the start.")
        assertContains(e.message.orEmpty(), offline.message!!)
        assertFalse(bucket.keys.contains("$PREFIX/workspace.json"), "the marker is written last, so the first start is not finished")
    }

    @Test
    fun `GET api storage says where the studio keeps what it saves`() = testApplication {
        val app = appOn("w1")
        firstStart(app)
        application { studioModule(app) }
        assertEquals("{\"mode\":\"s3\",\"location\":\"s3://test-bucket/proofset\"}", client.getText("/api/storage"))
    }

    @Test
    fun `with no bucket the studio keeps a folder, says so, and calls no object store`() = testApplication {
        val workspace = openWorkspace(dir.resolve("plain"), emptyMap(), openStore = { error("must not be opened") })
        val app = StudioApp(StudioConfig(dir.resolve("plain"), DEFAULT_PORT, null, examplesFolder), emptyMap(), workspace = workspace)
        runBlocking { seedIfNeeded(app) }
        assertNull(app.workspace.mirror)
        assertNull(app.storageLocation)
        application { studioModule(app) }
        assertEquals("{\"mode\":\"local\",\"location\":null}", client.getText("/api/storage"))
        assertEquals(setOf("workspace.json"), filesUnder(app.workspace.root).keys.filter { !it.contains('/') }.toSet())
    }
}
