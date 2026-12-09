package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.studioServer
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.netty.NettyApplicationEngine
import java.net.BindException
import kotlinx.coroutines.runBlocking

/** The port the studio prefers. Not 7070, the development server's port, so that the two can run side by side. */
const val DESKTOP_PORT = 7077

private const val STOP_GRACE_MS = 1000L
private const val STOP_TIMEOUT_MS = 5000L

/**
 * The studio's server inside this process, listening on [host] (127.0.0.1) on [port], the port that was really bound.
 */
class DesktopServer(
    private val engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>,
    val host: String,
    val port: Int
) {

    fun stop() = engine.stop(STOP_GRACE_MS, STOP_TIMEOUT_MS)
}

private fun Throwable.isBindFailure(): Boolean = generateSequence(this) { it.cause }.any { it is BindException }

private fun startOn(app: StudioApp, port: Int): DesktopServer {
    val engine = studioServer(app, port)

    try {
        engine.start(wait = false)
        val bound = runBlocking { engine.engine.resolvedConnectors().first() }
        return DesktopServer(engine, bound.host, bound.port)
    } catch (e: Throwable) {
        // Whatever the failed start made (threads, the application) is let go; the cause is what matters.
        runCatching { engine.stop(0, 0) }
        throw e
    }
}

/**
 * Starts the server on [preferredPort]; when that cannot be bound, on a port the system picks. The caller navigates to
 * [DesktopServer.port]. The page keeps small choices in localStorage, which belongs to an origin (port included), so
 * the preferred port keeps them from run to run.
 */
fun startDesktopServer(app: StudioApp, preferredPort: Int = DESKTOP_PORT): DesktopServer =
    try {
        startOn(app, preferredPort)
    } catch (e: Throwable) {
        if (!e.isBindFailure())
            throw e

        desktopLog.warn("Port {} is in use; starting on a port the system picks.", preferredPort)
        startOn(app = app, port = 0)
    }
