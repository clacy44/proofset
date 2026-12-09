package io.github.clacy44.creative.pipeline.generate

import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A fake provider and what it was sent can be collected once its test is over. The server is shared by every test of the
 * JVM, and a provider that it kept for good, with the bodies of its requests, ran the picture tests out of heap.
 */
class FakeProviderMemoryTest {
    private fun post(baseUrl: String, body: ByteArray): Int {
        val connection = URI(baseUrl + "/x").toURL().openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    /** A provider that answers one request and is then left to be collected: only the weak reference to it is kept. */
    private fun postedAndDropped(): WeakReference<FakeProvider> {
        val dropped = FakeProvider.replying(HttpReply(200, "{}"))
        assertEquals(200, post(dropped.baseUrl, ByteArray(10)))
        return WeakReference(dropped)
    }

    @Test
    fun `a provider that its test has dropped is collected after later ones, and a recent one still answers`() {
        val gone = postedAndDropped()
        val kept = FakeProvider.replying(HttpReply(200, "{}"))
        assertEquals(200, post(kept.baseUrl, ByteArray(10)))
        // Older providers are forgotten as new ones are made; the kept ones are the most recent.
        val later = List(40) { FakeProvider.replying(HttpReply(200, "{}")) }
        repeat(100) {
            if (gone.get() != null) {
                System.gc()
                Thread.sleep(20)
            }
        }
        assertNull(gone.get(), "the provider is collected")
        // The control: the provider that is still in use answers, and keeps what it was sent.
        assertEquals(200, post(later.last().baseUrl, ByteArray(10)))
        assertEquals(1, later.last().received.size)
        assertEquals(1, kept.received.size)
    }

    @Test
    fun `hundreds of providers that were sent large bodies do not run the heap out`() {
        // Each script holds 8 MB and each request is 2 MB: 200 of them held for good are over 1.6 GB.
        val body = ByteArray(2 * 1024 * 1024) { 'a'.code.toByte() }
        repeat(200) {
            val payload = ByteArray(8 * 1024 * 1024)
            val provider = FakeProvider.of { HttpReply(200, "{\"n\":${payload.size}}") }
            assertEquals(200, post(provider.baseUrl, body))
        }
    }
}
