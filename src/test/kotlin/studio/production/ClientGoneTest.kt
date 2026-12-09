package io.github.clacy44.creative.studio.production

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.api.clientWentAway
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.get
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.util.cio.ChannelWriteException
import io.ktor.utils.io.ClosedByteChannelException
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.channels.ClosedChannelException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * A subscriber that goes away is the ordinary end of a subscription: its stream ends quietly (no ERROR, no stack
 * trace), the job is unaffected, another subscriber of the same job keeps receiving, and nothing stays registered for
 * the client that is gone. Over a real socket, because the in-process test client does not close a channel the way a
 * browser does.
 */
class ClientGoneTest {
    @TempDir
    lateinit var dir: Path

    private fun open(port: Int, jobId: String): Pair<Socket, BufferedReader> {
        val socket = Socket("127.0.0.1", port)
        socket.soTimeout = 60_000
        socket.getOutputStream().write("GET /api/jobs/$jobId/events HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nAccept: text/event-stream\r\n\r\n".toByteArray())
        socket.getOutputStream().flush()
        return socket to BufferedReader(InputStreamReader(socket.getInputStream()))
    }

    @Test
    fun `a client that drops a job's event stream mid-way ends it quietly, the job finishes, and another subscriber keeps receiving`() {
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as ch.qos.logback.classic.Logger
        root.addAppender(appender)
        val app = providerApp(dir) { FakeGenerator(onCall = { delay(1_500.milliseconds) }) }
        app.jobRunner.keepAliveMs = 100 // a write to the gone client is tried every tenth of a second
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { studioModule(app) }.start(wait = false)

        try {
            runBlocking {
                val port = server.engine.resolvedConnectors().first().port
                val started = withContext(Dispatchers.IO) {
                    HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/campaigns/$GOLDEN/generations"))
                            .header("X-Studio-Request", "1").header("Content-Type", "application/json")
                            .POST(
                                HttpRequest.BodyPublishers.ofString(
                                    "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":2,\"provider\":\"gemini\"}"
                                )
                            ).build(),
                        HttpResponse.BodyHandlers.ofString()
                    )
                }
                assertEquals(202, started.statusCode(), started.body())
                val jobId = Regex("\"jobId\"\\s*:\\s*\"([^\"]+)\"").find(started.body())!!.groupValues[1]

                val (gone, goneIn) = open(port, jobId)
                val (stays, staysIn) = open(port, jobId)
                // The first subscriber reads until it has an event, then goes away without a word (a reset, as a closed
                // tab does).
                withTimeout(30.seconds) {
                    while (goneIn.readLine()?.startsWith("event:") != true) { /* headers and the retry line */ }
                }
                withContext(Dispatchers.IO) {
                    gone.setSoLinger(true, 0)
                    gone.close()
                }

                // The second one reads to the end of the stream.
                val text = StringBuilder()
                withTimeout(60.seconds) {
                    while (true) { val line = staysIn.readLine() ?: break; text.appendLine(line); if (line.startsWith("event: end")) break }
                }
                withContext(Dispatchers.IO) { stays.close() }
                assertTrue(text.contains("event: providerCall"), text.toString())
                assertTrue(text.contains("event: end"), "the second subscriber was sent the end of the stream")
                assertEquals(JobStatus.SUCCEEDED, app.awaitJob(jobId).status, "the job is unaffected")
                // The server notices the closed channel on its next write; give it the time the keep-alive needs, then
                // look.
                delay(1.seconds)
                assertEquals(0, app.jobRunner.watchers.get(), "nothing is left subscribed")
            }
        } finally {
            server.stop(100, 1_000)
            root.detachAppender(appender)
        }

        val errors = appender.list.filter { it.level.isGreaterOrEqual(Level.ERROR) }
        assertEquals(
            emptyList(),
            errors.map { it.formattedMessage + " " + (it.throwableProxy?.className ?: "") },
            "no ERROR is logged for a client that went away"
        )
    }

    @Test
    fun `only a closed or reset connection counts as a client that went away, and a failure of the server's own still ends in an ERROR line`() {
        val closed = ClosedByteChannelException(null)
        assertTrue(clientWentAway(closed))
        assertTrue(
            clientWentAway(
                ChannelWriteException(exception = closed)
            )
        )
        assertTrue(
            clientWentAway(
                RuntimeException("wrapped", ClosedChannelException())
            )
        )
        assertTrue(
            clientWentAway(
                IOException("An existing connection was forcibly closed by the remote host")
            )
        )
        assertTrue(
            !clientWentAway(IOException("cannot read the picture"))
        )
        assertTrue(!clientWentAway(IllegalStateException("a bug")))

        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as ch.qos.logback.classic.Logger
        root.addAppender(appender)

        try {
            testApplication {
                application {
                    studioModule(providerApp(dir) { FakeGenerator() })
                    routing { get("/boom") { throw IllegalStateException("a bug of the server") } }
                }
                assertEquals(500, client.get("/boom").status.value)
            }
        } finally {
            root.detachAppender(appender)
        }

        assertTrue(appender.list.any { it.level == Level.ERROR && it.formattedMessage.startsWith("Unhandled error on GET /boom") }, "the server's own failure is still logged as an error")
    }
}
