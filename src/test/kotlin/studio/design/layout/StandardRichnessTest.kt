package io.github.clacy44.creative.studio.design.layout

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

/** The standard richness of a plan type is scored once for a job, however many candidates ask for it. */
class StandardRichnessTest {
    @Test
    fun `three candidates of one plan type that ask at once, on other threads, cause one scoring while the first still scores, and another type causes another`() = runBlocking {
        val standards = StandardRichness()
        val scored = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val score: suspend () -> Double = {
            scored.incrementAndGet()
            gate.await()
            0.4
        }

        val asking = List(3) { async(Dispatchers.Default) { standards.of("arch", score) } }
        withTimeout(60.seconds) {
            while (scored.get() < 1)
                yield()
        }
        assertEquals(1, scored.get(), "the first scoring is under way and holds the gate")
        gate.complete(Unit)

        assertEquals(listOf(0.4, 0.4, 0.4), asking.awaitAll())
        assertEquals(1, scored.get(), "the other two read what the first scored")

        standards.of("orbit", score)
        standards.of("orbit", score)

        assertEquals(2, scored.get())
    }

    @Test
    fun `a scoring that throws is not kept, the lock is free, and the next call scores again`() = runBlocking {
        val standards = StandardRichness()
        val scored = AtomicInteger()

        assertFailsWith<IllegalStateException> {
            standards.of("arch") {
                scored.incrementAndGet()
                error("the measure stopped")
            }
        }
        val next = withTimeout(60.seconds) {
            standards.of("arch") {
                scored.incrementAndGet()
                0.4
            }
        }

        assertEquals(0.4, next)
        assertEquals(2, scored.get(), "the failure was not kept as a standard")
        assertEquals(0.4, standards.of("arch") { error("kept: no scoring is asked for") })
    }
}
