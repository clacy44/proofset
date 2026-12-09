package io.github.clacy44.creative.studio.brand

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.documentReferencing
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * R5-3: a read of a kit writes nothing, waits for the decode gate without holding a thread, and finds a deleted kit
 * missing.
 */
@Tag("slow")
class KitReadTest {
    @TempDir
    lateinit var dir: Path

    private fun tree(root: Path): Map<String, Int> = Files.walk(root).use { s ->
        s.filter { Files.isRegularFile(it) }.toList().associate { root.relativize(it).toString() to Files.readAllBytes(it).contentHashCode() }
    }

    @Test
    fun `no read of a kit, a creative or a picture writes, creates or removes a file in the workspace, not even for a moment`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        app.renderContexts.invalidate("migasol") // the next read loads the kit
        val before = tree(app.workspace.root)
        // Every change under the workspace, however short-lived, is seen by the watch on the kit's folder (a snapshot
        // file beside brand.json was one).
        val kitFolder = app.workspace.resolve("brands", "migasol")
        val watch = withContext(Dispatchers.IO) {
            kitFolder.fileSystem.newWatchService().also {
                kitFolder.register(it, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE)
            }
        }
        val paths = listOf(
            "/api/brands/migasol",
            "/api/brands",
            "$SQUARE_ES_PATH/render.png",
            SQUARE_ES_PATH,
            "/api/campaigns/$GOLDEN/matrix",
            "/api/campaigns/$GOLDEN"
        )

        for (path in paths) {
            assertEquals(HttpStatusCode.OK, client.get(path).status, path)
            app.renderContexts.invalidate("migasol")
        }

        val seen = mutableListOf<String>()

        while (true) {
            val key = withContext(Dispatchers.IO) { watch.poll(300, TimeUnit.MILLISECONDS) } ?: break
            key.pollEvents().forEach { seen += "${it.kind()} ${it.context()}" }
            key.reset()
        }

        withContext(Dispatchers.IO) { watch.close() }
        assertEquals(emptyList(), seen, "nothing was created, changed or removed in the kit's folder")
        assertEquals(before, tree(app.workspace.root), "and no file of the workspace differs after the reads")
    }

    @Test
    fun `with both decode permits taken and kit views waiting for them, health and a cached picture still answer at once`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        client.getBytes("$SQUARE_ES_PATH/render.png") // drawn once: the picture is cached from here on
        val pool = Executors.newFixedThreadPool(ImageGate.LIMIT)
        val taken = CountDownLatch(ImageGate.LIMIT)
        val letGo = CountDownLatch(1)

        try {
            repeat(ImageGate.LIMIT) { pool.submit { ImageGate.decoding { taken.countDown(); letGo.await(120, TimeUnit.SECONDS) } } }
            assertTrue(withContext(Dispatchers.IO) { taken.await(30, TimeUnit.SECONDS) })
            coroutineScope {
                // More kit views than there are threads of any pool, all waiting for a permit.
                val views = (1..48).map { async { client.get("/api/brands/migasol").status } }
                delay(500.milliseconds)
                val started = System.nanoTime()
                withTimeout(5.seconds) {
                    assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
                    assertEquals(HttpStatusCode.OK, client.getBytes("$SQUARE_ES_PATH/render.png").first.status)
                    assertEquals(HttpStatusCode.OK, client.get("/api/campaigns/$GOLDEN/matrix").status)
                }
                val ms = (System.nanoTime() - started) / 1_000_000
                assertTrue(ms < 2_000, "health, a picture and the matrix took $ms ms while 48 kit views were waiting")
                assertTrue(views.none { it.isCompleted }, "the kit views are still waiting for a permit")
                // The cause, not only the symptom: no thread of the process is blocked waiting for a permit (the two
                // holders are inside the gate, not waiting for it).
                val blocked = Thread.getAllStackTraces().filterValues { frames ->
                    frames.any { it.className.endsWith("ImageGate") && it.methodName == "decoding" } && frames.none { it.methodName == "counted" }
                }.size
                assertEquals(0, blocked, "threads waiting for a decode permit while 48 kit views wait")
                letGo.countDown()
                assertEquals(setOf(HttpStatusCode.OK), views.awaitAll().toSet())
            }
        } finally {
            letGo.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `a kit read that overlaps the deletion of the kit is a plain 404 with no loader problems`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val pool = Executors.newFixedThreadPool(ImageGate.LIMIT)
        val taken = CountDownLatch(ImageGate.LIMIT)
        val letGo = CountDownLatch(1)

        try {
            repeat(ImageGate.LIMIT) { pool.submit { ImageGate.decoding { taken.countDown(); letGo.await(120, TimeUnit.SECONDS) } } }
            assertTrue(withContext(Dispatchers.IO) { taken.await(30, TimeUnit.SECONDS) })
            coroutineScope {
                // The view has read its two files and is waiting for a permit when the kit is deleted.
                val view = async { client.get("/api/brands/larkwell") }
                delay(500.milliseconds)
                app.brands.delete("larkwell")
                letGo.countDown()
                val answer = view.await()
                val text = answer.bodyAsText()
                assertEquals(HttpStatusCode.NotFound, answer.status, text)
                assertTrue(!text.contains("problems"), text)
            }
        } finally {
            letGo.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `a kit written before there was a seal revision reads its seal as its revision, gets one when the workspace is opened, and an approval made before still counts`() {
        val app = realApp(dir)
        val c = app.campaigns.require(GOLDEN)
        val key = app.campaignViews.expectedKeys(c).first()
        app.documents.write(c.id, key, documentReferencing("ast_k2m9q4x1c8p7"))
        val file = app.brands.dir("migasol").resolve("kit.json")
        // As an older studio wrote it: a revision, and no seal revision.
        app.brands.write(
            "migasol",
            app.brands.readBrand("migasol")!!,
            app.brands.readMeta("migasol")!!.copy(revision = 4, sealRevision = 4)
        )
        app.reviews.writeReview(c.id, key, app.reviewOf(c.id, key, Status.PASS))
        app.reviews.approve(c.id, app.approvalOf(c.id, key))
        Files.writeString(
            file,
            Files.readString(file).lines().filterNot { it.contains("sealRevision") }.joinToString("\n").replace(
                Regex(",\\s*}\\s*$"),
                "\n}"
            )
        )
        assertEquals(null, app.brands.readMeta("migasol")!!.sealRevision, "the file has no seal revision")
        assertEquals(4L, app.brands.readMeta("migasol")!!.seal, "and reads as its revision")
        assertEquals(1, app.campaignViews.counts(c).approved, "an approval sealed before the change counts")
        // A read does not write it; opening the workspace does, once.
        assertEquals(null, app.brands.readMeta("migasol")!!.sealRevision)
        val opened = StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap())
        assertEquals(
            4L,
            opened.brands.readMeta("migasol")!!.sealRevision,
            "the file now holds sealRevision == revision"
        )
        assertEquals(4L, opened.brands.readMeta("migasol")!!.revision)
        assertEquals(
            1,
            opened.campaignViews.counts(opened.campaigns.require(GOLDEN)).approved,
            "and the approval still counts"
        )
    }
}
