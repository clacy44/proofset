package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.HoldingStore
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.mirroredApp
import io.github.clacy44.creative.studio.model.ExportRequest
import io.github.clacy44.creative.studio.model.ExportSelection
import io.github.clacy44.creative.studio.model.JobStatus
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import java.util.concurrent.BrokenBarrierException
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

// It only bounds a failure: a loaded machine with several test JVMs must not fail a correct run.
private const val BARRIER_LIMIT_SECONDS = 30L

/**
 * While the write of an export's record waits on the bucket, every thread of Dispatchers.Default must still be free for
 * other work: that write is blocking, so it belongs on the IO pool.
 */
class ExportThreadTest {
    @TempDir
    lateinit var dir: Path

    /** True when as many tasks as the pool has threads can all run on Dispatchers.Default at the same moment. */
    private suspend fun defaultPoolIsFree(): Boolean {
        val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val barrier = CyclicBarrier(threads)
        return try {
            coroutineScope {
                (1..threads)
                    .map { async(Dispatchers.Default) { barrier.await(BARRIER_LIMIT_SECONDS, TimeUnit.SECONDS) } }
                    .awaitAll()
            }
            true
        } catch (_: TimeoutException) {
            false
        } catch (_: BrokenBarrierException) {
            false
        }
    }

    @Test
    fun `the held write of the export record leaves the default dispatcher free`() = testApplication {
        val store = HoldingStore(MemoryObjectStore()) { it.endsWith("/export.json") }
        val app = mirroredApp(dir, store)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        try {
            store.armed = true
            val job = app.exporter.start(GOLDEN, ExportRequest(ExportSelection.ALL))
            assertTrue(
                withContext(Dispatchers.IO) { store.entered.await(60, TimeUnit.SECONDS) },
                "the export never reached the write of its record"
            )
            if (!defaultPoolIsFree()) fail("a thread of Dispatchers.Default was held by the write of the record")
            store.release.countDown()
            app.jobRunner.watch(job.id, 0) { }
            assertEquals(JobStatus.SUCCEEDED, app.jobRunner.find(job.id)?.status)
        } finally {
            store.release.countDown()
        }
    }
}
