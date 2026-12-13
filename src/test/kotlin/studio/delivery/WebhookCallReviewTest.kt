package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.assertNoPiece
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The tests the second independent review asked for on the outbound call. */
class WebhookCallReviewTest {
    private val stubs = Stubs()

    private val logs = CapturedLogs()

    private val waits = CopyOnWriteArrayList<Duration>()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private fun call(limit: Duration = 200.seconds) = WebhookCall(callTimeout = limit, wait = { waits += it })

    private val receipt = HttpReply(200, """{"driveFileId":"drive-0001"}""")

    private suspend fun WebhookCall.postTo(hook: Webhook, field: String = "driveFileId") = post(hook, "{}", field, "t")

    @Test
    fun `a 503 that says Retry-After 0 is still three posts, never six`() = runBlocking {
        val stub = stubs.replying(HttpReply(503, "no", mapOf("Retry-After" to "0")))

        val posted = call().postTo(stub.hook())

        assertEquals(PostKind.SERVER_ERROR, posted.kind)
        assertEquals(3, stub.received.size)
        assertEquals(listOf(3.seconds, 6.seconds), waits.toList())
        assertEquals(PostKind.RECEIPT, call().postTo(stubs.replying(receipt).hook()).kind, "control")
    }

    @Test
    fun `a receiver that sends the head and then stalls is not confirmed within the call limit, and one that declares too much is refused at once`() = runBlocking {
        HoldingServer.declaring(10).use {
            val posted = call(limit = 1.seconds).postTo(Webhook("${it.baseUrl}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY))

            assertEquals(PostKind.TIMED_OUT, posted.kind)
            assertEquals(1, it.requests)
            assertTrue(it.awaitLetGo(1, 5.seconds), "the connection was let go")
        }
        HoldingServer.trickling(100.milliseconds).use {
            val posted = call(limit = 1.seconds).postTo(Webhook("${it.baseUrl}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY))

            assertEquals(PostKind.OVERSIZED_REPLY, posted.kind, "a length over the cap is refused at once, without waiting for the drip")
            assertEquals(1, it.requests)
        }
        assertEquals(PostKind.RECEIPT, call(limit = 1.seconds).postTo(stubs.replying(receipt).hook()).kind, "control")
    }

    @Test
    fun `a reply of 100 KB sent in chunks with no length is cut off as too large`() = runBlocking {
        val stub = stubs.replying(HttpReply(200, """{"driveFileId":"drive-0001","pad":"${"x".repeat(100 * 1024)}"}""", unsized = true))

        val posted = call().postTo(stub.hook())

        assertEquals(PostKind.OVERSIZED_REPLY, posted.kind)
        assertEquals(1, stub.received.size)
        assertEquals(PostKind.RECEIPT, call().postTo(stubs.replying(receipt).hook()).kind, "control")
    }

    @Test
    fun `an empty answer, a null, an object, a list or a blank string is no receipt, and a value that says no value is none either`() = runBlocking {
        val bodies = listOf(
            "",
            """{"driveFileId":null}""",
            """{"driveFileId":{}}""",
            """{"driveFileId":[]}""",
            """{"driveFileId":"   "}""",
            """{"driveFileId":"null"}""",
            """{"driveFileId":"undefined"}""",
            """{"driveFileId":"false"}""",
            """{"driveFileId":false}""",
            """{"driveFileId":true}""",
            "[]"
        )

        for (body in bodies) {
            val stub = stubs.replying(HttpReply(200, body))

            assertEquals(PostKind.NO_RECEIPT, call().postTo(stub.hook()).kind, body)
            assertEquals(1, stub.received.size)
        }

        assertEquals(PostKind.RECEIPT, call().postTo(stubs.replying(receipt).hook()).kind, "control")
    }

    @Test
    fun `the summary's receipt is the JSON value true, and Send a test is as strict`() = runBlocking {
        for (body in listOf("""{"ok":"false"}""", """{"ok":"yes"}""", """{"ok":"true"}""", """{"ok":1}""", """{"ok":false}""", """{"ok":null}"""))
            assertEquals(PostKind.NO_RECEIPT, call().test(stubs.replying(HttpReply(200, body)).hook(), "{}", "ok", "test").kind, body)

        assertEquals(PostKind.RECEIPT, call().test(stubs.replying(HttpReply(200, """{"ok":true}""")).hook(), "{}", "ok", "test").kind, "control")
    }

    @Test
    fun `a redirect that keeps the method, 307 or 308, is not followed, so the second receiver gets nothing`() = runBlocking {
        val second = stubs.replying(receipt)

        for (status in listOf(307, 308)) {
            val first = stubs.replying(HttpReply(status, "", mapOf("Location" to second.baseUrl + STUB_PATH)))

            val posted = call().postTo(first.hook())

            assertEquals(PostKind.OTHER_STATUS, posted.kind, "$status")
            assertEquals(0, second.received.size, "the key header went nowhere")
        }

        assertEquals(PostKind.RECEIPT, call().postTo(second.hook()).kind, "control: it answers a direct post")
    }

    @Test
    fun `a secure address on a receiver that closes the handshake, or never answers it, is not sent and not tried again, and the sentence says so`() = runBlocking {
        val closing = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val acceptor = thread(isDaemon = true) {
            try {
                while (true)
                    closing.accept().close()
            } catch (_: IOException) {
                // Closed by the test.
            }
        }
        val plain = stubs.replying(receipt)

        try {
            val refused = call().postTo(Webhook("https://127.0.0.1:${closing.localPort}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY))
            val silent = call(limit = 1.seconds).postTo(Webhook("https://127.0.0.1:${plain.baseUrl.substringAfterLast(':')}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY))

            assertEquals(PostKind.NOT_SENT, refused.kind)
            assertEquals(PostOutcome.FAILED, refused.outcome)
            assertEquals(1, refused.tries, "not tried again")
            val what = if (refused.exception.orEmpty().startsWith("SSL")) "the secure connection" else "the connection"
            assertEquals("Not delivered: $what to the webhook could not be made (${refused.exception}); nothing was sent.", deliverySentence(refused))
            assertEquals("The test was not sent: $what to the webhook could not be made (${refused.exception}).", testSentence(refused))
            assertEquals(PostKind.NOT_SENT, silent.kind, "a handshake nobody answers is not sent either")
            assertEquals(1, silent.tries)
            assertEquals(0, plain.received.size)
            assertTrue("nothing was sent" in deliverySentence(silent).orEmpty() && "after it was sent" !in deliverySentence(silent).orEmpty())
            assertTrue("nothing was sent" !in deliverySentence(Posted(PostKind.NO_ANSWER, null, "SocketException", null, 1, 200)).orEmpty(), "control")
        } finally {
            closing.close()
            acceptor.join(2000)
        }
    }

    @Test
    fun `a key that cannot go into a header is an answer and not an exception, and nothing of it is logged`() = runBlocking {
        val stub = stubs.replying(receipt)
        val bad = "Vq7mT3xK9p\u0007Lz2wRb8NcY5dHs"

        val posted = call().postTo(stub.hook(key = bad))

        assertEquals(PostKind.NOT_SENT, posted.kind)
        assertEquals("IllegalArgumentException", posted.exception)
        assertEquals(0, stub.received.size)
        assertEquals("Not delivered: the request to the webhook could not be made (IllegalArgumentException); nothing was sent.", deliverySentence(posted))
        assertNoPiece(logs.text, "the log", bad)
        assertEquals(PostKind.RECEIPT, call().postTo(stub.hook()).kind, "control: a valid key posts")
    }

    @Test
    fun `the client's own log lines, which go through java util logging, name no host and no key`() = runBlocking {
        val lines = CopyOnWriteArrayList<String>()
        val handler = object : Handler() {
            override fun publish(record: LogRecord) {
                lines += record.message.orEmpty() + " " + record.thrown?.toString().orEmpty()
            }

            override fun flush() = Unit

            override fun close() = Unit
        }
        val root = Logger.getLogger("")
        root.addHandler(handler)

        try {
            call(limit = 1.seconds).postTo(deadHook())
            call().postTo(stubs.replying(HttpReply(200, "x".repeat(100 * 1024))).hook())
            HoldingServer.declaring(10).use { call(limit = 1.seconds).postTo(Webhook("${it.baseUrl}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY)) }
        } finally {
            root.removeHandler(handler)
        }

        assertFalse(lines.any { "127.0.0.1" in it }, lines.toString())
        assertFalse(lines.any { TEST_HOOK_KEY in it })
    }
}
