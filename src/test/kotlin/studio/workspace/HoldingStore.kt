package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.Path
import java.util.concurrent.BrokenBarrierException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible

private const val RELEASE_LIMIT_SECONDS = 60L

// It only bounds a failure: a loaded machine with several test JVMs must not fail a correct run.
private const val BARRIER_LIMIT_SECONDS = 30L

/** True when as many tasks as the pool has threads can all run on Dispatchers.Default at the same moment. */
suspend fun defaultPoolIsFree(): Boolean {
    val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    val barrier = CyclicBarrier(threads)

    return try {
        coroutineScope {
            (1..threads)
                .map {
                    async(Dispatchers.Default) {
                        runInterruptible { barrier.await(BARRIER_LIMIT_SECONDS, TimeUnit.SECONDS) }
                    }
                }
                .awaitAll()
        }
        true
    } catch (_: TimeoutException) {
        false
    } catch (_: BrokenBarrierException) {
        false
    }
}

/**
 * A bucket whose first put of a key that [holds] accepts waits on [release] once [armed], so that a test can hold one
 * write for as long as it likes and learn from [entered] that the write has begun. When [failAfterRelease] is given,
 * the held put throws it instead of storing.
 */
class HoldingStore(
    private val inner: ObjectStore,
    private val failAfterRelease: ObjectStoreException? = null,
    private val holds: (key: String) -> Boolean
) : ObjectStore by inner {

    @Volatile var armed = false
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    private val held = AtomicBoolean(false)

    override fun put(key: String, bytes: ByteArray) {
        if (armed && holds(key) && held.compareAndSet(false, true)) {
            entered.countDown()
            release.await(RELEASE_LIMIT_SECONDS, TimeUnit.SECONDS)
            failAfterRelease?.let { throw it }
        }

        inner.put(key, bytes)
    }
}

/** A studio, seeded from the examples, whose workspace is mirrored to [store]. */
suspend fun mirroredApp(dir: Path, store: ObjectStore): StudioApp {
    val workspace = Workspace(dir.resolve("workspace"), WorkspaceMirror(store, "held"))
    val app = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        emptyMap(),
        workspace
    )
    seedIfNeeded(app)
    return app
}
