package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.realApp
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir

private val WAIT_LIMIT = 10.seconds

/** A brand kit that has to be loaded waits for the decode gate without holding the thread that asked. */
class RenderContextThreadTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a kit that waits for the decode gate leaves its caller's thread free`() = runBlocking {
        val app = realApp(dir)
        app.renderContexts.invalidate("migasol")
        val taken = CountDownLatch(ImageGate.LIMIT)
        val release = CountDownLatch(1)
        // Every permit of the gate is held, so the load below has to wait for one.
        val holders = List(ImageGate.LIMIT) {
            async(Dispatchers.IO) {
                ImageGate.decodingOffThread {
                    taken.countDown()
                    release.await(60, TimeUnit.SECONDS)
                }
            }
        }

        try {
            assertTrue(withContext(Dispatchers.IO) { taken.await(60, TimeUnit.SECONDS) }, "the gate was not taken")
            // One thread for the load and for the probe: if the load blocked it, the probe could never run.
            val single = Dispatchers.Default.limitedParallelism(1)
            val loading = async(single) { app.renderContexts.forBrand("migasol") }
            assertEquals(42, withTimeout(WAIT_LIMIT) { async(single) { 42 }.await() })
            release.countDown()
            holders.awaitAll()
            assertEquals("migasol", withTimeout(60.seconds) { loading.await() }.brandId)
        } finally {
            release.countDown()
        }
    }
}
