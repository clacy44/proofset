package io.github.clacy44.creative.studio.asset.image

import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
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

/** A missing thumbnail is made by one request and read by the others, however many ask at once. */
class ThumbnailMakerTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `eight simultaneous requests for a missing thumbnail, thirty times over, all get a whole JPEG, and only one of them makes it`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val asset = app.assets.all().first()
        val path = app.assets.thumbnailPath(asset)
        val failures = mutableListOf<String>()
        var made = 0

        for (round in 1..30) {
            withContext(Dispatchers.IO) { Files.delete(path) }
            ImageGate.resetPeak()
            val answers = coroutineScope { (1..8)
                .map { async { client.get("/api/assets/${asset.id}/thumbnail") } }
                .awaitAll() }
            val bad = answers.filter { it.status != HttpStatusCode.OK }.map { it.status.value }

            if (bad.isNotEmpty())
                failures += "round $round: $bad"

            answers.filter { it.status == HttpStatusCode.OK }.forEach {
                val bytes = it.readRawBytes()

                if (bytes.take(2) != listOf(0xFF.toByte(), 0xD8.toByte()) ||
                    withContext(Dispatchers.IO) { ImageIO.read(ByteArrayInputStream(bytes)) } == null
                )
                    failures += "round $round: not a JPEG"
            }
            // One request decodes the original; the others wait for its file.
            made += if (ImageGate.peak == 1) 1 else 0
            assertTrue(Files.isRegularFile(path))
        }

        assertEquals(emptyList(), failures, "${failures.size} of 30 rounds failed")
        assertEquals(30, made, "in every round the decode gate saw one maker, not several")
        val left = withContext(Dispatchers.IO) {
            Files.list(path.parent).use { s -> s
                .map { it.fileName.toString() }
                .filter { it.endsWith(".part") }
                .toList() }
        }
        assertEquals(emptyList(), left)
    }
}
