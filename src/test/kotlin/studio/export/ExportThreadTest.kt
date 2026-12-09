package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.export.model.ExportRequest
import io.github.clacy44.creative.studio.export.model.ExportSelection
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.HoldingStore
import io.github.clacy44.creative.studio.workspace.defaultPoolIsFree
import io.github.clacy44.creative.studio.workspace.mirroredApp
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

/**
 * While the write of an export's record waits on the bucket, every thread of Dispatchers.Default must still be free for
 * other work: that write is blocking, so it belongs on the IO pool.
 */
class ExportThreadTest {
    @TempDir
    lateinit var dir: Path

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

            if (!defaultPoolIsFree())
                fail("a thread of Dispatchers.Default was held by the write of the record")

            store.release.countDown()
            app.jobRunner.watch(job.id, 0) { }
            assertEquals(JobStatus.SUCCEEDED, app.jobRunner.find(job.id)?.status)
        } finally {
            store.release.countDown()
        }
    }
}
