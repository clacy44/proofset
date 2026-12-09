package io.github.clacy44.creative.studio.brand.store

import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.routes.brandView
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/**
 * Holds the replacement of a brand's kit.json, which pauses a brand save between its two writes (brand.json is already
 * replaced).
 */
class SavePause {
    @Volatile var armed = false
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)

    fun move(from: Path, to: Path) {
        if (armed && to.fileName.toString() == "kit.json") {
            entered.countDown()
            check(release.await(60, TimeUnit.SECONDS)) { "the paused save was never released" }
        }

        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

/**
 * A studio with the real catalog and renderer over a workspace whose file moves go through [pause], seeded from the
 * examples.
 */
fun pausableApp(dir: Path, pause: SavePause): StudioApp =
    StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        emptyMap(),
        workspace = Workspace(dir.resolve("workspace"), pause::move)
    )
        .also { runBlocking { seedIfNeeded(it) } }

/**
 * The brand as a second save would write it: another name and another accent color (which is drawn, so the seal moves
 * too), and the next revision.
 */
fun changedKit(brand: Brand, meta: BrandKitMeta): Pair<Brand, BrandKitMeta> =
    brand.copy(name = brand.name + " (changed)", accentColor = "#00AA55") to meta.copy(revision = meta.revision + 1, sealRevision = meta.seal + 1)

/** A brand kit's content and its revision are one saved pair (R2). */
class BrandPairTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a render object built while a save is between its two writes has the old content with the old revision or the new with the new, never a mix`() {
        val pause = SavePause()
        val app = pausableApp(dir, pause)
        val before = app.brands.readMeta("migasol")!!
        val oldName = app.brands.readBrand("migasol")!!.name
        val (brand, meta) = changedKit(app.brands.readBrand("migasol")!!, before)
        app.renderContexts.invalidate("migasol") // a cache miss at that instant, as after every save

        pause.armed = true
        val pool = Executors.newFixedThreadPool(2)

        try {
            val saving = pool.submit { app.brands.write("migasol", brand, meta) }
            assertTrue(pause.entered.await(30, TimeUnit.SECONDS), "the save reached its second write")
            val loading = pool.submit<Pair<String, Long>> {
                runBlocking { app.renderContexts.forBrand("migasol") }.let { it.kit.brand.name to it.revision }
            }

            try {
                loading.get(500, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                // waiting for the save to finish is the expected way to stay consistent
            }

            pause.release.countDown()
            saving.get(30, TimeUnit.SECONDS)
            val seen = loading.get(30, TimeUnit.SECONDS)
            val allowed = setOf(oldName to before.revision, brand.name to meta.revision)
            assertTrue(seen in allowed, "the render object holds ${seen.first} at revision ${seen.second}; each of the two saved states is $allowed")
        } finally {
            pause.release.countDown()
            pool.shutdownNow()
        }

        // And the same asked again afterwards.
        val after = runBlocking { app.renderContexts.forBrand("migasol") }
        assertEquals(brand.name to meta.revision, after.kit.brand.name to after.revision)
    }

    @Test
    fun `the brand view read during a save between its two writes is one saved pair too`() {
        val pause = SavePause()
        val app = pausableApp(dir, pause)
        val before = app.brands.readMeta("migasol")!!
        val oldName = app.brands.readBrand("migasol")!!.name
        val (brand, meta) = changedKit(app.brands.readBrand("migasol")!!, before)
        pause.armed = true
        val pool = Executors.newFixedThreadPool(2)

        try {
            val saving = pool.submit { app.brands.write("migasol", brand, meta) }
            assertTrue(pause.entered.await(30, TimeUnit.SECONDS))
            val viewing = pool.submit<Pair<String, Long>> {
                runBlocking { brandView(app, "migasol") }.let { it.brand.name to it.meta.revision }
            }

            try {
                viewing.get(500, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                // see above
            }

            pause.release.countDown()
            saving.get(30, TimeUnit.SECONDS)
            assertTrue(
                viewing.get(30, TimeUnit.SECONDS) in setOf(oldName to before.revision, brand.name to meta.revision)
            )
        } finally {
            pause.release.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `a kit view that waits for the decode gate does not hold the pair lock, so reads and saves of the kit go on`() {
        val pause = SavePause()
        val app = pausableApp(dir, pause)
        val before = app.brands.readMeta("migasol")!!
        val (brand, meta) = changedKit(app.brands.readBrand("migasol")!!, before)
        val pool = Executors.newFixedThreadPool(4)
        val inGate = CountDownLatch(ImageGate.LIMIT)
        val letGo = CountDownLatch(1)

        try {
            // Every decode permit is taken, as it is while pictures are being decoded for other requests.
            repeat(ImageGate.LIMIT) { pool.submit { ImageGate.decoding { inGate.countDown(); letGo.await(60, TimeUnit.SECONDS) } } }
            assertTrue(inGate.await(30, TimeUnit.SECONDS))
            val viewing = pool.submit<Any> { runBlocking { brandView(app, "migasol") } }
            Thread.sleep(300)
            assertTrue(!viewing.isDone, "the kit view is waiting for a decode permit")
            val others = pool.submit<Long> {
                app.brands.readPair("migasol")!!.meta.revision
                app.brands.write("migasol", brand, meta)
                app.brands.readMeta("migasol")!!.revision
            }
            assertEquals(
                meta.revision,
                others.get(10, TimeUnit.SECONDS),
                "a read and a save were not held up by the waiting view (the pair lock is free)"
            )
            letGo.countDown()
            viewing.get(30, TimeUnit.SECONDS)
        } finally {
            letGo.countDown()
            pool.shutdownNow()
        }
    }
}
