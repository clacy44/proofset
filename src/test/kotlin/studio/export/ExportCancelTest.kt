package io.github.clacy44.creative.studio.export

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.export.model.ExportRequest
import io.github.clacy44.creative.studio.export.model.ExportSelection
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.HoldingStore
import io.github.clacy44.creative.studio.workspace.mirroredApp
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

private const val REFUSAL = "The test bucket refused the export record."

/** What an export does when its job is cancelled while the record of the export is being written. */
class ExportCancelTest {
    @TempDir
    lateinit var dir: Path

    /**
     * Starts an export of one creative, holds the write of its record, cancels the job, then lets the write go and
     * waits for the job to end. Every wait is on a latch or on the job's own end, never on a sleep.
     */
    private suspend fun cancelledDuringRecordWrite(app: StudioApp, store: HoldingStore): Job {
        store.armed = true
        val started = app.exporter.start(GOLDEN, ExportRequest(ExportSelection.ALL))
        assertTrue(
            withContext(Dispatchers.IO) { store.entered.await(60, TimeUnit.SECONDS) },
            "the export never reached the write of its record"
        )
        // The held write cannot end, so this returns once the cancel is delivered (the runner stops waiting after 2 s).
        app.jobRunner.cancel(started.id)
        store.release.countDown()
        app.jobRunner.watch(started.id, 0) { }
        return assertNotNull(app.jobRunner.find(started.id))
    }

    @Test
    fun `an export cancelled while its record is written keeps the export folder and its record`() = testApplication {
        val store = HoldingStore(MemoryObjectStore()) { it.endsWith("/export.json") }
        val app = mirroredApp(dir, store)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))

        try {
            val job = cancelledDuringRecordWrite(app, store)
            assertEquals(JobStatus.CANCELLED, job.status)
            val records = app.exports.list(GOLDEN)
            assertEquals(1, records.size, "the record of the export is kept")
            val folder = app.workspace.exportDir(GOLDEN, records.single().id)
            assertTrue(Files.isRegularFile(folder.resolve("manifest.json")))
        } finally {
            store.release.countDown()
        }
    }

    @Test
    fun `an export that fails while it is cancelled ends with the failure's own sentence and leaves no folder`() =
        testApplication {
            val refusal = ObjectStoreException(StoreProblem.OFFLINE, REFUSAL)
            val store = HoldingStore(MemoryObjectStore(), refusal) { it.endsWith("/export.json") }
            val app = mirroredApp(dir, store)
            application { studioModule(app) }
            client.build(GOLDEN, listOf(SQUARE_ES))

            try {
                val job = cancelledDuringRecordWrite(app, store)
                assertEquals(JobStatus.FAILED, job.status)
                assertEquals(REFUSAL, job.error)
                assertEquals(emptyList(), app.exports.list(GOLDEN))
                val exports = app.workspace.resolve("campaigns", GOLDEN, "exports")
                assertTrue(withContext(Dispatchers.IO) { !Files.isDirectory(exports) || Files.list(exports).use { it.findAny().isEmpty } })
            } finally {
                store.release.countDown()
            }
        }
}
