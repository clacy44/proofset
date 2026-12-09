package io.github.clacy44.creative.studio.workspace

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

/**
 * Writes that run a few at a time on their own threads while the caller goes on, for one export:
 * [write] queues one (it suspends while too many are queued, so memory stays bounded) and [finish] waits for all of
 * them. Each write is a [Workspace.writeBytes]: the mirror first, then the folder. After the first failure no more
 * start, and [finish] throws it. A cancelled caller stops waiting at once and holds no thread; the writes that were
 * queued go on until [abandon], which the owner of the batch calls when it gives up.
 */
class UploadBatch internal constructor(
    private val ws: Workspace,
    parallelism: Int
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(parallelism))
    private val room = Semaphore(parallelism * 2)
    private val pending = ConcurrentLinkedQueue<Deferred<Unit>>()
    private val failure = AtomicReference<Throwable?>()

    /**
     * Queues the write of [bytes] to [path]. Throws the failure of an earlier write of this batch, if there was one.
     * With no mirror there is nothing to wait for, so the file is written before this returns, in order, and a failure
     * is thrown from this call, as it was before there was a bucket.
     */
    suspend fun write(path: Path, bytes: ByteArray) {
        failure.get()?.let { throw it }

        if (ws.mirror == null) {
            withContext(Dispatchers.IO) { ws.writeBytes(path, bytes) }
            return
        }

        room.acquire()
        pending.add(scope.async<Unit> {
            try {
                if (failure.get() == null)
                    ws.writeBytes(path, bytes)
            } catch (e: Throwable) {
                failure.compareAndSet(null, e)
            } finally {
                room.release()
            }
        })
    }

    /** Waits for every queued write; throws the first failure. */
    suspend fun finish() {
        pending.toList().awaitAll()
        failure.get()?.let { throw it }
    }

    /**
     * Stops what has not started and waits for what has, so that nothing is written after this returns, even when the
     * caller is cancelled: a half-finished upload would otherwise outlive the export that wanted it. Never throws.
     */
    suspend fun abandon() {
        failure.compareAndSet(null, CancelledWrites())
        withContext(NonCancellable) { pending.toList().joinAll() }
        scope.cancel()
    }

    private class CancelledWrites : IOException("The writes of this batch were cancelled.")
}
