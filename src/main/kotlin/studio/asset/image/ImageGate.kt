package io.github.clacy44.creative.studio.asset.image

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

/**
 * The one place that decodes pictures for the studio's own use (uploads, duplicates, generated heroes, library storage,
 * thumbnails, palette suggestion, brand kits): at most [LIMIT] decodes at a time in the whole process, however many
 * requests arrive. A decoded picture of 40 megapixels is about 160 MB, so an unbounded number of them is a way to
 * exhaust the heap. A caller that is on a request thread (or on a thread of the shared compute pool) must not wait for
 * a permit there: it uses [decodingOffThread], which waits as a suspended coroutine, holding no thread, and decodes on
 * the IO dispatcher. [decoding] waits by blocking, for a caller that is already on a thread of its own (the IO
 * dispatcher, a test). Both take permits from the same count. [peak] is the most decodes ever in flight at once (read
 * by the tests).
 */
object ImageGate {
    const val LIMIT = 2
    private val permits = Semaphore(LIMIT)
    private val active = AtomicInteger()
    private val highest = AtomicInteger()

    val peak: Int get() = highest.get()

    fun resetPeak() = highest.set(0)

    private fun <T> counted(block: () -> T): T {
        val now = active.incrementAndGet()
        highest.accumulateAndGet(now, ::maxOf)

        try {
            return block()
        } finally {
            active.decrementAndGet()
        }
    }

    // Blocking wait: called only on Dispatchers.IO or the start thread; coroutines elsewhere use decodingOffThread.
    fun <T> decoding(block: () -> T): T {
        runBlocking { permits.acquire() }

        try {
            return counted(block)
        } finally {
            permits.release()
        }
    }

    /** Waits for a permit without holding a thread, then runs [block] on the IO dispatcher. */
    suspend fun <T> decodingOffThread(block: () -> T): T {
        permits.acquire()

        try {
            return withContext(Dispatchers.IO) { counted(block) }
        } finally {
            permits.release()
        }
    }
}
