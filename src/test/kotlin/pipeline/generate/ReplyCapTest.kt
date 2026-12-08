package io.github.clacy44.creative.pipeline.generate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import okhttp3.Request

/** The reply cap, an OkHttp interceptor: a reply of more than the limit is refused, one of the limit is read whole. */
class ReplyCapTest {
    private fun read(body: String, limit: Long, unsized: Boolean = false): String {
        val provider = FakeProvider.replying(HttpReply(200, body, unsized = unsized))
        val http = providerHttp.newBuilder().addInterceptor(ReplyCap(limit, "Test")).build()
        val request = Request.Builder().url(provider.baseUrl + "/x").build()
        return http.newCall(request).execute().use { it.body?.string().orEmpty() }
    }

    @Test
    fun `a reply of exactly the limit is read whole, and one byte more is refused`() {
        assertEquals(2000, read("x".repeat(2000), 2000).length)
        val e = assertFailsWith<ReplyTooLarge> { read("x".repeat(2001), 2000) }
        assertTrue(e.message.orEmpty().startsWith("Test sent a reply of more than"), e.message)
    }

    @Test
    fun `a reply with no declared length is read whole at the limit, and one byte more is refused`() {
        val provider = FakeProvider.replying(HttpReply(200, "x".repeat(2000), unsized = true))
        val request = Request.Builder().url(provider.baseUrl + "/x").build()
        // The control: the reply does declare no length, so only the cut-off at limit + 1 can refuse it.
        providerHttp.newCall(request).execute().use { assertEquals(-1L, it.body?.contentLength()) }
        assertEquals(2000, read("x".repeat(2000), 2000, unsized = true).length)
        assertFailsWith<ReplyTooLarge> { read("x".repeat(2001), 2000, unsized = true) }
    }

    @Test
    fun `a body is read through one source, so that what it counts and buffers is not lost`() {
        val provider = FakeProvider.replying(HttpReply(200, "x".repeat(2000)))
        val http = providerHttp.newBuilder().addInterceptor(ReplyCap(2000, "Test")).build()
        http.newCall(Request.Builder().url(provider.baseUrl + "/x").build()).execute().use {
            val body = checkNotNull(it.body)
            assertSame(body.source(), body.source())
        }
    }

    @Test
    fun `an empty reply is read as empty`() {
        assertEquals("", read("", 10))
    }

    @Test
    fun `a refusal is found in the cause chain of what an SDK throws`() {
        val wrapped = IllegalStateException("outer", RuntimeException("middle", ReplyTooLarge("Test", 5)))
        assertNotNull(wrapped.tooLarge)
        assertNull(IllegalStateException("outer", RuntimeException("middle")).tooLarge)
    }
}
