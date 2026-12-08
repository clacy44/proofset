package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.studio.LOOPBACK_HOST
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

// Windows retries a connection to a port nothing listens on for about two seconds before the refusal arrives.
private const val OUTSIDE_CONNECT_MS = 8000

@Tag("slow")
class DesktopServerTest {
    @TempDir
    lateinit var dir: Path

    private val running = mutableListOf<DesktopServer>()
    private val client = HttpClient.newHttpClient()

    private fun app() = StudioApp(StudioConfig(dir.resolve("workspace"), 0, null, dir.resolve("examples")), emptyMap())

    private fun start(preferredPort: Int): DesktopServer = startDesktopServer(app(), preferredPort).also { running += it }

    private fun health(port: Int): HttpResponse<String> =
        client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/health")).build(), HttpResponse.BodyHandlers.ofString())

    private fun refuses(port: Int) = assertFailsWith<ConnectException> { Socket().use { it.connect(InetSocketAddress(LOOPBACK_HOST, port), 2000) } }

    @AfterTest
    fun stopAll() = running.forEach { runCatching { it.stop() } }

    @Test
    fun `on port 0 the server binds the loopback address and answers health over a real socket`() {
        val server = start(0)
        assertTrue(server.port in 1..65535, "the bound port was ${server.port}")
        val answer = health(server.port)
        assertEquals(200, answer.statusCode())
        assertTrue(answer.body().startsWith("""{"ok":true"""), answer.body())
    }

    private fun outsideAddresses(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp }
            .flatMap { it.inetAddresses.toList() }
            .filter { !it.isLoopbackAddress }

    @Test
    fun `no other address of the machine accepts a connection to the server's port`() {
        val others = outsideAddresses()
        assumeTrue(
            others.isNotEmpty(),
            "this machine has no up interface with an address other than loopback; nothing to connect to"
        )
        // Positive control: a socket bound to every address of the machine does accept a connection at an address of
        // this list.
        ServerSocket(0).use { open ->
            Socket().use { it.connect(InetSocketAddress(others.first(), open.localPort), 2000) }
        }
        val server = start(0)
        others.forEach { address ->
            assertFailsWith<ConnectException>("an address of the machine accepted a connection to port ${server.port}") {
                Socket().use { it.connect(InetSocketAddress(address, server.port), OUTSIDE_CONNECT_MS) }
            }
        }
    }

    @Test
    fun `with the preferred port held the server starts on another port and says which`() {
        ServerSocket(0, 50, InetAddress.getByName(LOOPBACK_HOST)).use { held ->
            val server = start(held.localPort)
            assertNotEquals(held.localPort, server.port)
            assertEquals(200, health(server.port).statusCode())
        }
    }

    @Test
    fun `the preferred port is used when it is free`() {
        val free = ServerSocket(0, 50, InetAddress.getByName(LOOPBACK_HOST)).use { it.localPort }
        assertEquals(free, start(free).port)
    }

    @Test
    fun `after stop the port refuses connections`() {
        val server = start(0)
        assertEquals(200, health(server.port).statusCode())
        server.stop()
        refuses(server.port)
    }
}
