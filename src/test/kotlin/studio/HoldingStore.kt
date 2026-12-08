package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.store.Workspace
import io.github.clacy44.creative.studio.store.WorkspaceMirror
import io.github.clacy44.creative.studio.store.seedIfNeeded
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val RELEASE_LIMIT_SECONDS = 60L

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
