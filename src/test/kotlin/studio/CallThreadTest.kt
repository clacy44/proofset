package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.api.STUDIO_REQUEST_HEADER
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.WorkspaceMirror
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/** A bucket whose puts wait on a latch once [armed], so that a test can hold one write for as long as it likes. */
private class GatedStore(private val inner: ObjectStore) : ObjectStore by inner {
    @Volatile var armed = false
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)

    override fun put(key: String, bytes: ByteArray) {
        if (armed) {
            entered.countDown()
            release.await(RELEASE_LIMIT_SECONDS, TimeUnit.SECONDS)
        }

        inner.put(key, bytes)
    }
}

private const val RELEASE_LIMIT_SECONDS = 60L

/**
 * Runs the studio on a real Netty server with one call thread. testApplication cannot show this: it runs handlers on
 * its own dispatcher, never on Netty's call group.
 */
class CallThreadTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a write held by a slow bucket does not stop another connection from being answered`() {
        val gate = GatedStore(MemoryObjectStore())
        val workspace = Workspace(dir.resolve("workspace"), WorkspaceMirror(gate, "callthread"))
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
            emptyMap(),
            workspace = workspace,
            catalog = testCatalog,
            tokensFor = ::stubTokens
        )
        runBlocking { seedIfNeeded(app) }
        val server = studioServer(app, port = 0) { callGroupSize = 1 }
        server.start(wait = false)
        val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()

        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            val base = "http://127.0.0.1:$port"
            gate.armed = true
            val write = http.sendAsync(
                HttpRequest
                    .newBuilder(URI("$base/api/campaigns/$GOLDEN/archive"))
                    .header(STUDIO_REQUEST_HEADER, "1")
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build(),
                HttpResponse.BodyHandlers.ofString()
            )
            assertTrue(gate.entered.await(10, TimeUnit.SECONDS), "the write never reached the bucket")
            val health = http.sendAsync(
                HttpRequest.newBuilder(URI("$base/api/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString()
            )

            val answer = try {
                health.get(1, TimeUnit.SECONDS)
            } catch (_: TimeoutException) {
                fail("GET /api/health was not answered within 1 second while a write waited on the bucket")
            }

            assertEquals(200, answer.statusCode())
            gate.release.countDown()
            assertEquals(200, write.get(10, TimeUnit.SECONDS).statusCode())
        } finally {
            gate.release.countDown()
            server.stop(0, 1000)
        }
    }
}
