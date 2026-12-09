package io.github.clacy44.creative.studio.workspace

import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.io.TempDir

/**
 * On Windows a replace of a file is refused while another handle is open on it (a read in flight, or another replace).
 * replaceFile is the one owner of replacing a file, and it waits that out for a short, bounded time.
 */
class ReplaceFileTest {
    @TempDir
    lateinit var dir: Path

    private val target get() = dir.resolve("target.json")

    private fun staged(name: String, text: String): Path = dir.resolve(name).also { Files.writeString(it, text) }

    @Test
    fun `a replace waits for a reader that lets go within a moment, and the reader then sees the new file`() {
        Files.writeString(target, "old")
        val reading = Files.newInputStream(target)
        val pool = Executors.newSingleThreadExecutor()

        try {
            pool.submit { Thread.sleep(80); reading.close() }
            replaceFile(staged("new.tmp", "new"), target)
            assertEquals("new", Files.readString(target))
        } finally {
            reading.close()
            pool.shutdownNow()
        }
    }

    @Test
    fun `a replace that meets a reader for longer than it waits fails with the original refusal, after the patience it was given`() {
        Files.writeString(target, "old")
        Files.newInputStream(target).use {
            val started = System.nanoTime()
            assertFailsWith<AccessDeniedException> { replaceFile(staged("late.tmp", "late"), target, patienceMs = 250) }
            val ms = (System.nanoTime() - started) / 1_000_000
            assertTrue(ms in 200..1500, "it waited $ms ms")
            assertEquals("old", Files.readString(target), "nothing half done")
        }
    }

    @Test
    fun `the default patience is at least a second, because a reader can lose the processor while it holds its handle on a loaded machine`() {
        assertTrue(REPLACE_PATIENCE_MS.milliseconds >= 1.seconds, "the default patience is $REPLACE_PATIENCE_MS ms")
    }

    @Test
    fun `a refusal that is not an open handle is thrown at once, not waited out`() {
        val started = System.nanoTime()
        assertFailsWith<NoSuchFileException> { replaceFile(staged("orphan.tmp", "x"), dir.resolve("missing-folder/target.json"), patienceMs = 5_000) }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue(ms < 1_000, "it took $ms ms")
    }

    @Test
    fun `a hundred replaces against readers that are always reading all succeed, and every read sees a whole file`() {
        // What is checked here is that no read is ever torn and that every replace lands in the end, not how long the
        // product waits. Three readers that never stop keep a handle open nearly all the time, and on a loaded machine
        // one replace was seen refused
        // for 2.8 s. So this test is patient for far longer than the product is; the product's own patience has its two tests above.
        Files.writeString(target, "{\"n\":0}")
        val stop = AtomicBoolean(false)
        val pool = Executors.newFixedThreadPool(3)
        val torn = AtomicInteger()
        repeat(3) {
            pool.submit {
                while (!stop.get()) {
                    val text = Files.readString(target)

                    if (!text.startsWith("{\"n\":") || !text.endsWith("}"))
                        torn.incrementAndGet()

                    Thread.sleep(1)
                }
            }
        }

        try {
            for (i in 1..100)
                replaceFile(staged("w$i.tmp", "{\"n\":$i}"), target, patienceMs = 10_000)
        } finally {
            stop.set(true)
            pool.shutdown()
            pool.awaitTermination(10, TimeUnit.SECONDS)
        }

        assertEquals(0, torn.get())
        assertEquals("{\"n\":100}", Files.readString(target))
    }

    @Test
    fun `two replaces of one file at the same moment both succeed, a hundred times over`() {
        Files.writeString(target, "start")
        val pool = Executors.newFixedThreadPool(2)

        try {
            for (round in 1..100) {
                val go = CountDownLatch(1)
                val both = (1..2).map { w ->
                    val temp = staged("r${round}_$w.tmp", "round $round writer $w")
                    pool.submit { go.await(); replaceFile(temp, target) }
                }
                go.countDown()
                both.forEach { it.get(10, TimeUnit.SECONDS) }
            }
        } finally {
            pool.shutdownNow()
        }

        assertTrue(Files.readString(target).startsWith("round 100"))
    }
}
