package io.github.clacy44.creative.studio

import io.github.clacy44.creative.studio.api.RequestGuard
import io.github.clacy44.creative.studio.api.installErrorMapping
import io.github.clacy44.creative.studio.api.installRoutes
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.singlePageApplication
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The studio has one local user and no login, so it listens on the loopback address only. */
const val LOOPBACK_HOST = "127.0.0.1"

// The studio serves its own page on the loopback interface, where TLS has nothing to protect.
@Suppress("HttpUrlsUsage")
fun loopbackOrigin(port: Int): String = "http://$LOOPBACK_HOST:$port/"

/**
 * The server for [app], on [port] and not yet started (port 0 lets the system pick one). [configure] adjusts the Netty
 * engine; the studio gives none, and a test uses it to shrink the call thread group.
 */
fun studioServer(
    app: StudioApp,
    port: Int = app.config.port,
    configure: NettyApplicationEngine.Configuration.() -> Unit = {}
): EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration> =
    embeddedServer(
        Netty,
        configure = {
            connector {
                this.port = port
                host = LOOPBACK_HOST
            }
            configure()
        }
    ) { studioModule(app) }

/** The plugins, the /api routes, and the built front end (with a fallback to index.html for client-side routes). */
fun Application.studioModule(app: StudioApp) {
    install(ContentNegotiation) { json(studioJson) }
    install(SSE)
    install(StatusPages) {
        installErrorMapping { app.scrubPaths(redactConfigured(it, app.providerService.secretValues())) }
    }

    // After StatusPages, so its refusals are answered in the error envelope. It covers the API and the web files.
    install(RequestGuard)

    // Handlers write to files and, with a bucket, to S3, and Netty pins each connection to one call thread. Running
    // every call on the IO pool keeps a slow write from holding up the other connections on that thread.
    intercept(ApplicationCallPipeline.Call) { withContext(Dispatchers.IO) { proceed() } }

    routing {
        installRoutes(app)

        val web = app.config.web
        when {
            web == null -> {}
            !Files.isDirectory(web) -> log.warn(
                "The front end folder $web does not exist; serving the API only. " +
                    "Build it with: cd studio-web && npm run build"
            )
            else -> singlePageApplication {
                filesPath = web.toString()
                defaultPage = "index.html"
            }
        }
    }
}
