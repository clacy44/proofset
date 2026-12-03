package io.github.clacy44.creative.generate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking

class HttpTest {
    private var calls = 0

    private fun sendStatuses(vararg statuses: Int): HttpReply = runBlocking {
        sendWithRetries(Duration.ZERO) {
            calls++
            HttpReply(statuses[calls - 1], "reply $calls")
        }
    }

    @Test
    fun `a 200 is returned after one call`() {
        assertEquals(200, sendStatuses(200).status)
        assertEquals(1, calls)
    }

    @Test
    fun `a 404 is returned after one call`() {
        assertEquals(404, sendStatuses(404).status)
        assertEquals(1, calls)
    }

    @Test
    fun `two 503 replies then a 200 return the 200 after three calls`() {
        assertEquals(200, sendStatuses(503, 503, 200).status)
        assertEquals(3, calls)
    }

    @Test
    fun `three 503 replies return the last one after three calls`() {
        assertEquals(HttpReply(503, "reply 3"), sendStatuses(503, 503, 503))
        assertEquals(3, calls)
    }
}
