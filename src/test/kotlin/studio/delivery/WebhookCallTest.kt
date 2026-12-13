package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.assertNoPiece
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl

/** A piece of reply text that no sentence, log line or answer of the studio may hold. */
private const val REPLY_MARK = "ZQ81replytextmark"

private const val RECEIPT_BODY = """{"driveFileId":"drive-0001","note":"$REPLY_MARK"}"""

class WebhookCallTest {
    private val stubs = Stubs()

    private val logs = CapturedLogs()

    @AfterTest
    fun closeAll() {
        stubs.close()
        logs.detach()
    }

    private val waits = CopyOnWriteArrayList<Duration>()

    private fun call(limit: Duration = 200.seconds) = WebhookCall(callTimeout = limit, wait = { waits += it })

    private fun reply(status: Int, body: String = """{"note":"$REPLY_MARK"}""") = HttpReply(status, body)

    private fun stubOf(vararg replies: HttpReply) = stubs.replying(*replies)

    private suspend fun WebhookCall.postTo(stub: WebhookStub, maxTries: Int = 3): Posted =
        post(stub.hook(), """{"event":"x"}""", "driveFileId", "t", maxTries)

    @Test
    fun `a post is a POST to the saved path with the key header, the JSON type and the body as given, and nothing else of ours`() = runBlocking {
        val stub = stubOf(reply(200, RECEIPT_BODY))
        val body = """{"event":"creative.exported","note":"caf\u00e9"}"""

        val posted = call().post(stub.hook(), body, "driveFileId", "t")

        assertEquals(PostKind.RECEIPT, posted.kind)
        assertEquals(1, stub.received.size, "control: exactly one request, so the counts below are the rule's")
        val request = stub.received.single()
        assertEquals("POST", request.method)
        assertEquals(STUB_PATH, request.path)
        assertNull(request.query)
        assertEquals(listOf(TEST_HOOK_KEY), request.header("x-make-apikey"))
        assertEquals(listOf("application/json; charset=utf-8"), request.header("Content-Type"))
        assertEquals(body, request.body)
        assertTrue(request.header("X-Studio-Request").isEmpty(), "the studio's own header never goes out")
        val ours = setOf("host", "content-length", "content-type", "connection", "user-agent", "accept-encoding", "x-make-apikey")
        assertEquals(emptySet(), request.headers.keys.map { it.lowercase() }.toSet() - ours)
        assertEquals("x-make-apikey", WEBHOOK_KEY_HEADER)
    }

    @Test
    fun `the client has the limits the webhook sets and follows no redirect, which the provider client's own limit does not`() {
        val client = WebhookCall().client

        assertEquals(200_000, client.readTimeoutMillis)
        assertEquals(200_000, client.writeTimeoutMillis)
        assertEquals(200_000, client.callTimeoutMillis)
        assertEquals(20_000, client.connectTimeoutMillis)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertEquals(30_000, WebhookCall().testClient.callTimeoutMillis)
        assertEquals(10_000, providerHttp.readTimeoutMillis, "control: the override is what makes it 200 s")
        assertEquals(0, providerHttp.callTimeoutMillis)
    }

    private class Row(
        val name: String,
        val replies: List<HttpReply>,
        val posts: Int,
        val kind: PostKind,
        val waits: List<Duration> = emptyList()
    )

    @Test
    fun `each answer of the receiver is told by the table - how many posts, what the creative is left as, and whether the delivery stops`() = runBlocking {
        val again = listOf(3.seconds, 6.seconds)
        val rows = listOf(
            Row("a receipt", listOf(reply(200, RECEIPT_BODY)), 1, PostKind.RECEIPT),
            Row("503", listOf(reply(503)), 3, PostKind.SERVER_ERROR, again),
            Row("500", listOf(reply(500)), 3, PostKind.SERVER_ERROR, again),
            Row("422", listOf(reply(422)), 3, PostKind.SERVER_ERROR, again),
            Row("500 then a receipt", listOf(reply(500), reply(200, RECEIPT_BODY)), 2, PostKind.RECEIPT, listOf(3.seconds)),
            Row("503 twice then a receipt", listOf(reply(503), reply(503), reply(200, RECEIPT_BODY)), 3, PostKind.RECEIPT, again),
            Row("no answer", listOf(HttpReply(0, "")), 1, PostKind.NO_ANSWER),
            Row("Accepted", listOf(reply(200, "Accepted")), 1, PostKind.ACCEPTED_ONLY),
            Row("accepted, quoted, any case", listOf(reply(200, " \"aCCepted\" \n")), 1, PostKind.ACCEPTED_ONLY),
            Row("Accepted with a 202", listOf(reply(202, "Accepted")), 1, PostKind.ACCEPTED_ONLY),
            Row("401", listOf(reply(401)), 1, PostKind.KEY_REFUSED),
            Row("403", listOf(reply(403)), 1, PostKind.KEY_REFUSED),
            Row("200 with an empty object", listOf(reply(200, "{}")), 1, PostKind.NO_RECEIPT),
            Row("200 with a number as the receipt", listOf(reply(200, """{"driveFileId":12,"note":"$REPLY_MARK"}""")), 1, PostKind.NO_RECEIPT),
            Row("200 with an empty receipt", listOf(reply(200, """{"driveFileId":"","note":"$REPLY_MARK"}""")), 1, PostKind.NO_RECEIPT),
            Row("200 with false as the receipt", listOf(reply(200, """{"driveFileId":false,"note":"$REPLY_MARK"}""")), 1, PostKind.NO_RECEIPT),
            Row("200 that is not JSON", listOf(reply(200, "<html>$REPLY_MARK</html>")), 1, PostKind.NO_RECEIPT),
            Row("200 with a list", listOf(reply(200, "[\"$REPLY_MARK\"]")), 1, PostKind.NO_RECEIPT),
            Row("404", listOf(reply(404)), 1, PostKind.OTHER_STATUS),
            Row("400", listOf(reply(400)), 1, PostKind.OTHER_STATUS),
            Row("410", listOf(reply(410)), 1, PostKind.OTHER_STATUS),
            Row("429", listOf(reply(429)), 1, PostKind.OTHER_STATUS),
            Row("202 with a receipt", listOf(reply(202, RECEIPT_BODY)), 1, PostKind.NO_RECEIPT),
            Row("201 with a receipt", listOf(reply(201, RECEIPT_BODY)), 1, PostKind.NO_RECEIPT),
            Row("202 with a queued note", listOf(reply(202, """{"queued":true}""")), 1, PostKind.NO_RECEIPT),
            Row("202 with no body", listOf(reply(202, "")), 1, PostKind.NO_RECEIPT),
            Row("204", listOf(reply(204, "")), 1, PostKind.NO_RECEIPT),
            Row("502", listOf(reply(502)), 1, PostKind.GATEWAY_ERROR),
            Row("504", listOf(reply(504)), 1, PostKind.GATEWAY_ERROR),
            Row("524", listOf(reply(524)), 1, PostKind.GATEWAY_ERROR),
            Row("522", listOf(reply(522)), 3, PostKind.SERVER_ERROR, again)
        )

        for (row in rows) {
            waits.clear()
            val stub = stubOf(*row.replies.toTypedArray())

            val posted = call().postTo(stub)

            assertEquals(row.kind, posted.kind, row.name)
            assertEquals(row.posts, stub.received.size, "${row.name}: posts")
            assertEquals(row.posts, posted.tries, "${row.name}: tries")
            assertEquals(row.waits, waits.toList(), "${row.name}: waits")
            assertEquals(row.kind.stops, posted.stops, "${row.name}: stops")

            for (sentence in listOfNotNull(deliverySentence(posted), testSentence(posted), posted.toString()))
                assertFalse(REPLY_MARK in sentence, "${row.name}: a sentence holds the reply")
        }

        assertEquals(setOf(PostKind.NO_ANSWER, PostKind.ACCEPTED_ONLY, PostKind.NO_RECEIPT, PostKind.GATEWAY_ERROR), rows.map { it.kind }.filter { it.stops && it.outcome == PostOutcome.NOT_CONFIRMED }.toSet())
        assertEquals(PostOutcome.FAILED, PostKind.KEY_REFUSED.outcome)
        assertTrue(PostKind.KEY_REFUSED.stops)
        assertEquals(PostOutcome.DELIVERED, PostKind.RECEIPT.outcome)
    }

    @Test
    fun `a port with nothing listening is tried three times with the waits, then failed, and the delivery goes on`() = runBlocking {
        val posted = call().post(deadHook(), "{}", "driveFileId", "t")

        assertEquals(PostKind.UNREACHABLE, posted.kind)
        assertEquals(PostOutcome.FAILED, posted.outcome)
        assertFalse(posted.stops)
        assertEquals(3, posted.tries)
        assertEquals(listOf(3.seconds, 6.seconds), waits.toList())
        assertEquals("ConnectException", posted.exception)
    }

    @Test
    fun `a receipt that is not a clean token still delivers and is not kept, a clean one is kept, and true is a receipt`() = runBlocking {
        val odd = stubOf(reply(200, """{"driveFileId":"has spaces and caf\u00e9"}"""))
        val clean = stubOf(reply(200, """{"driveFileId":"1AbC-dEf_gH.ij:k"}"""))
        val long = stubOf(reply(200, """{"driveFileId":"${"a".repeat(129)}"}"""))
        val yes = stubOf(reply(200, """{"ok":true}"""))

        val oddPosted = call().postTo(odd)
        assertEquals(PostKind.RECEIPT, oddPosted.kind)
        assertNull(oddPosted.receipt)
        assertEquals("1AbC-dEf_gH.ij:k", call().postTo(clean).receipt)
        assertNull(call().postTo(long).receipt)
        assertEquals(PostKind.RECEIPT, call().post(yes.hook(), "{}", "ok", "t").kind)
        assertNull(call().post(yes.hook(), "{}", "ok", "t").receipt)
        assertEquals(PostKind.NO_RECEIPT, call().post(yes.hook(), "{}", "driveFileId", "t").kind)
    }

    @Test
    fun `a reply of 100 KB is not read, is not confirmed and stops, and the same receipt in a small body is delivered`() = runBlocking {
        val padding = "x".repeat(100 * 1024)
        val big = stubOf(reply(200, """{"driveFileId":"drive-0001","pad":"$padding"}"""))
        val small = stubOf(reply(200, """{"driveFileId":"drive-0001"}"""))

        val posted = call().postTo(big)

        assertEquals(PostKind.OVERSIZED_REPLY, posted.kind)
        assertEquals(1, big.received.size)
        assertTrue(posted.stops)
        assertEquals(PostKind.RECEIPT, call().postTo(small).kind, "control")
    }

    @Test
    fun `a redirect is not followed - one post, failed, and the second server gets nothing - and the second server does answer a direct post`() = runBlocking {
        val second = stubOf(reply(200, RECEIPT_BODY))
        val first = stubs.of { HttpReply(302, "", mapOf("Location" to second.baseUrl + STUB_PATH)) }

        val posted = call().postTo(first)

        assertEquals(PostKind.OTHER_STATUS, posted.kind)
        assertEquals(302, posted.status)
        assertEquals(1, first.received.size)
        assertEquals(0, second.received.size)
        assertEquals(PostKind.RECEIPT, call().postTo(second).kind, "control: it answers a direct post")
        assertTrue(second.received.single().header("x-make-apikey").isNotEmpty())
    }

    @Test
    fun `a call that runs out of time is not confirmed, is not sent again and stops, and one that answers in time is delivered`() = runBlocking {
        HoldingServer().use { holding ->
            val hook = Webhook("${holding.baseUrl}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY)

            val posted = call(limit = 1.seconds).post(hook, "{}", "driveFileId", "t")

            assertEquals(PostKind.TIMED_OUT, posted.kind)
            assertEquals(PostOutcome.NOT_CONFIRMED, posted.outcome)
            assertTrue(posted.stops)
            assertEquals(1, posted.tries)
            assertEquals(1, holding.requests, "no second request")
            assertEquals(emptyList(), waits.toList())
            assertEquals(1L, posted.limitSeconds)
        }

        val slow = stubs.of {
            Thread.sleep(300)
            reply(200, RECEIPT_BODY)
        }
        assertEquals(PostKind.RECEIPT, call(limit = 2.seconds).postTo(slow).kind, "control")
    }

    @Test
    fun `a cancel ends the call at once and the server sees the connection let go, where without it the call is still waiting`() = runBlocking {
        HoldingServer().use { holding ->
            val hook = Webhook("${holding.baseUrl}$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY)
            val job = launch(Dispatchers.Default) { call().post(hook, "{}", "driveFileId", "t") }

            assertTrue(holding.awaitRequests(1, 5.seconds))
            delay(1000.milliseconds)
            assertTrue(job.isActive, "control: without a cancel it is still waiting after a second")

            val start = TimeSource.Monotonic.markNow()
            job.cancelAndJoin()

            assertTrue(start.elapsedNow() < 1.seconds, "the cancel ended it within a second")
            assertTrue(holding.awaitLetGo(1, 2.seconds), "the server saw the connection let go")
        }
    }

    @Test
    fun `one line per post names the label, the status and the outcome and never the address, the host, the key, a reply or a message`() = runBlocking {
        call().postTo(stubOf(reply(200, RECEIPT_BODY)))
        call().postTo(stubOf(reply(503)))
        call().post(deadHook(), "{}", "driveFileId", "t")
        call().postTo(stubOf(HttpReply(0, "")))

        val said = logs.messages.toSet()
        assertContains(said, "Delivery t: HTTP 200, delivered (try 1 of 3)")
        assertContains(said, "Delivery t: HTTP 503, server error (try 1 of 3)")
        assertContains(said, "Delivery t: HTTP 503, server error (try 3 of 3)")
        assertContains(said, "Delivery t: not reached (ConnectException) (try 3 of 3)")
        assertTrue(said.any { it.startsWith("Delivery t: no answer (") && it.endsWith(") (try 1 of 3)") }, said.toString())
        assertTrue(logs.messages.size > 6, "control: lines were captured")
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_TOKEN, REPLY_MARK)
        assertFalse("127.0.0.1" in logs.text, "the log names no host")
        assertFailsWith<AssertionError> { assertNoPiece("a line with $TEST_HOOK_KEY in it", "a planted line", TEST_HOOK_KEY) }
    }

    @Test
    fun `Send a test posts once with the shorter limit and does not wait or send again`() = runBlocking {
        val stub = stubOf(reply(503))

        val posted = call().test(stub.hook(), """{"event":"x"}""", "ok", "test")

        assertEquals(PostKind.SERVER_ERROR, posted.kind)
        assertEquals(1, stub.received.size)
        assertEquals(emptyList(), waits.toList())
        assertEquals(30L, posted.limitSeconds)
    }

    @Test
    fun `the sentences of a delivery and of a test are the studio's words for each answer, and a test never says Retry`() {
        fun posted(kind: PostKind, status: Int? = null, exception: String? = null, tries: Int = 3) = Posted(kind, status, exception, null, tries, 200)

        assertNull(deliverySentence(posted(PostKind.RECEIPT, 200)))
        assertEquals(
            "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. Delivery stopped. Make keeps what it is sent while a scenario is off: clear the webhook's queue before you switch it on, then choose Retry.",
            deliverySentence(posted(PostKind.ACCEPTED_ONLY, 200, tries = 1))
        )
        assertEquals("The webhook refused the key (HTTP 401). Replace the key in Settings, then choose Retry.", deliverySentence(posted(PostKind.KEY_REFUSED, 401, tries = 1)))
        assertEquals("Not delivered: the webhook answered HTTP 503 three times.", deliverySentence(posted(PostKind.SERVER_ERROR, 503)))
        assertEquals("Not delivered: the webhook answered HTTP 422 three times.", deliverySentence(posted(PostKind.SERVER_ERROR, 422)))
        assertEquals("Not delivered: the webhook could not be reached (UnknownHostException), three tries.", deliverySentence(posted(PostKind.UNREACHABLE, exception = "UnknownHostException")))
        assertEquals(
            "Not confirmed: no answer within 200 seconds. The webhook may have filed it. Delivery stopped; look at the scenario's history before you choose Retry.",
            deliverySentence(posted(PostKind.TIMED_OUT, exception = "SocketTimeoutException", tries = 1))
        )
        assertEquals(
            "Not confirmed: the connection closed after it was sent (SocketException). The webhook may have filed it. Delivery stopped; look at the scenario's history before you choose Retry.",
            deliverySentence(posted(PostKind.NO_ANSWER, exception = "SocketException", tries = 1))
        )
        assertEquals(
            "Not confirmed: the webhook answered HTTP 200 without a receipt, so its scenario may have filed it. Delivery stopped; check the scenario's Webhook response.",
            deliverySentence(posted(PostKind.NO_RECEIPT, 200, tries = 1))
        )
        assertEquals("Not delivered: the webhook answered HTTP 404.", deliverySentence(posted(PostKind.OTHER_STATUS, 404, tries = 1)))

        assertEquals("The webhook answered with a receipt: the address and the key work.", testSentence(posted(PostKind.RECEIPT, 200, tries = 1)))
        assertEquals(
            "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. Switch the scenario on, then send the test again.",
            testSentence(posted(PostKind.ACCEPTED_ONLY, 200, tries = 1))
        )
        assertEquals("The webhook refused the key (HTTP 401). Replace the key, then send the test again.", testSentence(posted(PostKind.KEY_REFUSED, 401, tries = 1)))
        assertEquals("The webhook refused the key (HTTP 403). Replace the key, then send the test again.", testSentence(posted(PostKind.KEY_REFUSED, 403, tries = 1)))
        assertEquals("The test was not delivered: the webhook answered HTTP 503.", testSentence(posted(PostKind.SERVER_ERROR, 503, tries = 1)))
        assertEquals("The test was not delivered: the webhook answered HTTP 404.", testSentence(posted(PostKind.OTHER_STATUS, 404, tries = 1)))
        assertEquals("The test was not delivered: the webhook could not be reached (UnknownHostException).", testSentence(posted(PostKind.UNREACHABLE, exception = "UnknownHostException", tries = 1)))
        assertEquals(
            "No answer within 30 seconds, so the test may have reached the webhook. Look at the scenario's history, then send the test again.",
            testSentence(Posted(PostKind.TIMED_OUT, null, "SocketTimeoutException", null, 1, 30))
        )
        assertEquals(
            "The connection closed after the test was sent (SocketException), so the test may have reached the webhook. Look at the scenario's history, then send the test again.",
            testSentence(posted(PostKind.NO_ANSWER, exception = "SocketException", tries = 1))
        )
        assertEquals(
            "The webhook's answer was too large to read, so the test may have reached the webhook. Look at the scenario's history, then send the test again.",
            testSentence(posted(PostKind.OVERSIZED_REPLY, tries = 1))
        )
        assertEquals(
            "The webhook answered HTTP 200 without a receipt. Check that the scenario's Webhook response returns {\"ok\": true}, then send the test again.",
            testSentence(posted(PostKind.NO_RECEIPT, 200, tries = 1))
        )

        for (kind in PostKind.entries)
            assertFalse("Retry" in testSentence(posted(kind, 401, "SocketException", 1)), "$kind: a test has no Retry")

        assertNotNull(deliverySentence(posted(PostKind.OVERSIZED_REPLY)))
    }
}
