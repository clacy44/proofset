package io.github.clacy44.creative.studio.asset.image

import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

/** S5: however many requests decode pictures at once, at most two decodes are in flight in the whole process. */
class ImageGateTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the gate lets two decodes run at once and holds the rest`() {
        ImageGate.resetPeak()
        val running = AtomicInteger()
        val seenAtOnce = AtomicInteger()
        val start = CountDownLatch(1)
        val threads = List(8) {
            Thread {
                start.await()
                ImageGate.decoding {
                    seenAtOnce.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    Thread.sleep(60)
                    running.decrementAndGet()
                }
            }.apply { this.start() }
        }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(ImageGate.LIMIT, seenAtOnce.get(), "two ran together, never more")
        assertEquals(ImageGate.LIMIT, ImageGate.peak)
    }

    @Test
    fun `eight uploads at once decode at most two at a time and every one is answered 201`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        ImageGate.resetPeak()
        val answers = coroutineScope {
            (1..8).map { n ->
                async { client.upload(pngBytes(1800, 1800, rgb = 0x101010 * n), "photo-$n.png", uploadMeta(), "image/png") }
            }.awaitAll()
        }

        for (answer in answers)
            assertEquals(HttpStatusCode.Created, answer.status, answer.bodyAsText().take(300))

        assertTrue(ImageGate.peak in 1..ImageGate.LIMIT, "most decodes at once: ${ImageGate.peak}")
    }

    @Test
    fun `four simultaneous requests for a thumbnail that is missing all get a whole JPEG, and no part file is left`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val asset = app.assets.all().first()
        val path = app.assets.thumbnailPath(asset)
        withContext(Dispatchers.IO) { Files.delete(path) }
        ImageGate.resetPeak()
        val answers = coroutineScope { (1..4)
            .map { async { client.get("/api/assets/${asset.id}/thumbnail") } }
            .awaitAll() }
        val sizes = answers.map { answer ->
            assertEquals(HttpStatusCode.OK, answer.status)
            val bytes = answer.readRawBytes()
            assertEquals(listOf(0xFF.toByte(), 0xD8.toByte()), bytes.take(2))
            assertTrue(
                withContext(Dispatchers.IO) { ImageIO.read(ByteArrayInputStream(bytes)) } != null,
                "a JPEG that can be read"
            )
            bytes.size
        }
        assertEquals(1, sizes.toSet().size, "the same picture every time")
        assertTrue(ImageGate.peak in 1..ImageGate.LIMIT)
        assertTrue(Files.isRegularFile(path))
        val left = withContext(Dispatchers.IO) {
            Files.list(path.parent).use { s -> s
                .map { it.fileName.toString() }
                .filter { it.endsWith(".part") }
                .toList() }
        }
        assertEquals(emptyList(), left)
    }
}
