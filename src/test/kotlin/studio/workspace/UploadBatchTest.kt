package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.io.TempDir

private val WAIT_LIMIT = 10.seconds
private val STILL_WAITING = 500.milliseconds

/** What a batch of uploads does to the coroutine that feeds it. */
class UploadBatchTest {
    @TempDir
    lateinit var dir: Path

    private fun file(workspace: Workspace, number: Int): Path =
        workspace.root.resolve("campaigns/a/exports/e1/f$number.png")

    @Test
    fun `a write that waits for room holds no thread, and cancelling the caller ends the wait`() = runBlocking {
        val store = HoldingStore(MemoryObjectStore()) { true }
        val workspace = Workspace(dir.resolve("workspace"), WorkspaceMirror(store, "batch"))
        val batch = workspace.uploads(parallelism = 1)
        // One thread for the caller and for the probe below: if the caller blocked it, the probe could never run.
        val single = Dispatchers.Default.limitedParallelism(1)
        store.armed = true
        val caller = launch(single) { repeat(3) { batch.write(file(workspace, it), byteArrayOf(it.toByte())) } }
        try {
            assertTrue(withContext(Dispatchers.IO) { store.entered.await(60, TimeUnit.SECONDS) }, "no write began")
            // Room is for two queued writes, and the first is held, so the caller waits in its third write.
            assertEquals(42, withTimeout(WAIT_LIMIT) { async(single) { 42 }.await() })
            caller.cancel()
            withTimeout(WAIT_LIMIT) { caller.join() }
            assertTrue(caller.isCancelled)
        } finally {
            store.release.countDown()
            caller.cancel()
        }
        batch.abandon()
    }

    @Test
    fun `abandon called by a cancelled caller still waits for the write that began`() = runBlocking {
        val store = HoldingStore(MemoryObjectStore()) { true }
        val workspace = Workspace(dir.resolve("workspace"), WorkspaceMirror(store, "batch"))
        val batch = workspace.uploads(parallelism = 1)
        store.armed = true
        batch.write(file(workspace, 0), byteArrayOf(0))
        val outcome = CompletableDeferred<Boolean>()
        try {
            assertTrue(withContext(Dispatchers.IO) { store.entered.await(60, TimeUnit.SECONDS) }, "no write began")
            val owner = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    // True only when abandon came back normally and after the held write was let go.
                    val returned = try {
                        batch.abandon()
                        true
                    } catch (e: CancellationException) {
                        outcome.complete(false)
                        throw e
                    } catch (_: Throwable) {
                        false
                    }
                    outcome.complete(returned && store.release.count == 0L)
                }
            }
            owner.cancel()
            // The write is still held, so abandon must still be waiting for it: an abandon that came back would have
            // completed the outcome by now.
            assertNull(withTimeoutOrNull(STILL_WAITING) { outcome.await() }, "abandon came back with the write held")
            store.release.countDown()
            assertTrue(withTimeout(WAIT_LIMIT) { outcome.await() }, "abandon came back before the write ended")
            assertTrue(Files.exists(file(workspace, 0)), "the write that began did not finish")
        } finally {
            store.release.countDown()
        }
    }
}
