package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.job.MAX_ACTIVE_JOBS
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Who can call the server (S1): a page from another origin cannot make this studio do anything, whether it reads the
 * answer or not. The test client (client) sends the header the front end sends; bare does not, which is what a request
 * from another page looks like.
 */
@Tag("slow")
class RequestGuardTest {
    @TempDir
    lateinit var dir: Path

    private val campaign = "summer-refresh"

    /**
     * Every file of the workspace with its size and time, so that a refused request can be shown to have left nothing
     * changed.
     */
    private fun snapshot(app: StudioApp): Map<String, String> = Files.walk(app.workspace.root).use { paths ->
        paths.filter { Files.isRegularFile(it) }.toList().associate {
            app.workspace.root.relativize(it).toString() to (Files.size(it).toString() + "/" + Files.getLastModifiedTime(it).toMillis())
        }
    }

    private fun frontEnd(): Path {
        val web = dir.resolve("web")
        Files.createDirectories(web)
        Files.writeString(web.resolve("index.html"), "<html>front end</html>")
        return web
    }

    private fun appWithWeb(web: Path?) = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, web, dir.resolve("examples")),
        emptyMap()
    )

    @Test
    fun `a request that changes something is refused without the studio header, whatever its content type, and leaves no file behind`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val approval = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/es-MX/approval"
        val before = snapshot(app)
        val answers = mutableListOf<HttpResponse>()

        for (type in listOf(ContentType.Text.Plain, ContentType.Application.FormUrlEncoded, ContentType.Application.Json))
            for (url in listOf("/api/campaigns/$campaign/produce", "/api/campaigns/$GOLDEN/generations", "/api/campaigns/$campaign/archive", approval, "/api/brands/larkwell/save-check"))
                answers += bare.post(url) { contentType(type); setBody("{\"revision\":1,\"provider\":\"placeholder\"}") }

        // The asset upload as a multipart form, which is the one form a page can send without a preflight.
        answers += bare.upload(pngBytes(40, 40), "logo.png", uploadMeta(), "image/png")

        for (answer in answers)
            assertError(answer, HttpStatusCode.Forbidden, "forbidden")

        assertEquals(before, snapshot(app), "no file was written, changed or removed")
        assertTrue(
            app.jobRunner.active(campaign).isEmpty() && app.jobRunner.active(GOLDEN).isEmpty(),
            "and no job was queued"
        )
        // DELETE and PUT are changing requests too.
        assertError(bare.delete("/api/campaigns/$campaign"), HttpStatusCode.Forbidden, "forbidden")
        assertEquals(before, snapshot(app))
    }

    /**
     * Sends [path] exactly as written (a query after "?" is kept), which the client's own url parsing would otherwise
     * reinterpret ("//api" as a host).
     */
    private suspend fun HttpClient.spelled(path: String, site: String?): HttpResponse = request("") {
        method = HttpMethod.Get
        url {
            encodedPath = path.substringBefore('?')
            path.substringAfter('?', "").takeIf { it.isNotEmpty() }?.split('&')?.forEach { pair -> encodedParameters.append(pair.substringBefore('='), pair.substringAfter('=', "")) }
        }

        if (site != null)
            header("Sec-Fetch-Site", site)
    }

    private suspend fun HttpClient.delete(url: String) = request(url) { method = HttpMethod.Delete }

    @Test
    fun `the same requests with the header are let through`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val archived = client.post("/api/campaigns/$campaign/archive") { setBody("") }
        assertEquals(HttpStatusCode.OK, archived.status, archived.bodyAsText())
        val uploaded = client.upload(pngBytes(40, 40), "logo.png", uploadMeta(), "image/png")
        assertEquals(HttpStatusCode.Created, uploaded.status, uploaded.bodyAsText())
        // Past the guard the answer is the route's own: no review exists, so no approval.
        val approval = client.post("/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/es-MX/approval") { contentType(ContentType.Application.Json); setBody("{\"revision\":1}") }
        assertNotEquals(HttpStatusCode.Forbidden, approval.status, approval.bodyAsText())
        // Asking what a brand-kit save would do is a POST: it needs the header, and with it the answer is the route's
        // own.
        val check = client.post("/api/brands/larkwell/save-check") { contentType(ContentType.Application.Json); setBody("{}") }
        assertNotEquals(HttpStatusCode.Forbidden, check.status, check.bodyAsText())
        // Reading needs no header.
        assertEquals(HttpStatusCode.OK, bare.get("/api/health").status)
        assertEquals(HttpStatusCode.OK, bare.get("/api/campaigns").status)
    }

    @Test
    fun `reading changes nothing in the workspace`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val asset = app.assets.all().first().id
        val before = snapshot(app)

        for (url in listOf(
            "/api/health",
            "/api/campaigns",
            "/api/campaigns/$campaign",
            "/api/campaigns/$GOLDEN/matrix",
            "/api/campaigns/$campaign/reviews",
            "/api/brands",
            "/api/brands/migasol",
            "/api/assets",
            "/api/assets/$asset",
            "/api/assets/$asset/original",
            "/api/assets/$asset/usage",
            "/api/providers",
            "/api/formats",
            "/api/templates",
            "/api/fonts",
            "/api/fonts/Inter/400",
            "/api/jobs",
            "/api/campaigns/$campaign/exports",
            "/api/campaigns/$campaign/brief.json"
        )) {
            val answer = bare.get(url)
            assertTrue(answer.status.value < 500, "$url: ${answer.status}")
        }

        assertEquals(before, snapshot(app))
    }

    @Test
    fun `a request for any host name but this machine's own is refused, on an API route and on a web file`() = testApplication {
        val app = appWithWeb(frontEnd())
        application { studioModule(app) }

        for (host in listOf("evil.example", "evil.example:7191", "127.0.0.1.evil.example", "localhost.evil.example:7191", "10.0.0.5:7191", "[::2]:7191", "192.168.1.9")) {
            assertError(bare.get("/api/health") { header(HttpHeaders.Host, host) }, HttpStatusCode.Forbidden, "forbidden")
            assertError(bare.get("/") { header(HttpHeaders.Host, host) }, HttpStatusCode.Forbidden, "forbidden")
            assertError(
                bare.get("/campaigns/golden") { header(HttpHeaders.Host, host) },
                HttpStatusCode.Forbidden,
                "forbidden"
            )
            assertError(
                bare.get("/api/fonts/Inter/400") { header(HttpHeaders.Host, host) },
                HttpStatusCode.Forbidden,
                "forbidden"
            )
        }

        for (host in listOf("127.0.0.1", "127.0.0.1:7191", "localhost", "LOCALHOST:3000", "[::1]", "[::1]:7191")) {
            assertEquals(HttpStatusCode.OK, bare.get("/api/health") { header(HttpHeaders.Host, host) }.status, host)
            assertEquals("<html>front end</html>", bare.get("/") { header(HttpHeaders.Host, host) }.bodyAsText(), host)
        }
    }

    @Test
    fun `every answer says it may not be framed, read from another origin or sniffed, including errors, pictures and web files`() = testApplication {
        val app = appWithWeb(frontEnd())
        application { studioModule(app) }
        val own = app.assets.all()
        val answers = buildList {
            add(bare.get("/api/health"))
            add(bare.get("/api/nope"))
            add(bare.get("/"))
            add(bare.get("/api/health") { header(HttpHeaders.Host, "evil.example") })
            add(bare.post("/api/campaigns"))

            if (own.isNotEmpty())
                add(bare.get("/api/assets/${own.first().id}/thumbnail"))
        }

        for (answer in answers) {
            assertEquals("DENY", answer.headers["X-Frame-Options"], answer.status.toString())
            assertEquals("frame-ancestors 'none'", answer.headers["Content-Security-Policy"])
            assertEquals("same-origin", answer.headers["Cross-Origin-Resource-Policy"])
            assertEquals(listOf("nosniff"), answer.headers.getAll("X-Content-Type-Options"), "said once")
        }
    }

    /** Waits until every job in [ids] has ended, so that none still writes under the workspace when it is removed. */
    private suspend fun settled(app: StudioApp, ids: List<String>) = withTimeout(60.seconds) {
        while (ids.any { app.jobRunner.find(it)?.status?.isActive != false })
            delay(20.milliseconds)
    }

    @Test
    fun `the ninth job that is queued or running is refused 429 busy, before any job file is written`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val gates = List(MAX_ACTIVE_JOBS) { CompletableDeferred<Unit>() }
        val started = gates.mapIndexed { i, gate -> app.jobRunner.submit(JobKind.PRODUCE, "c$i", buildJsonObject {}) { gate.await(); null } }
        val ids = started.map { it.id }.toMutableList()

        try {
            val files = { Files.list(app.workspace.root.resolve("jobs")).use { it.toList().size } }
            val before = files()
            val refused = assertFailsWith<ApiException> { app.jobRunner.submit(JobKind.PRODUCE, "c9", buildJsonObject {}) { null } }
            assertEquals(HttpStatusCode.TooManyRequests, refused.status)
            assertEquals("busy", refused.code)
            // The same through a route.
            val answer = client.post("/api/campaigns/$GOLDEN/generations") {
                contentType(ContentType.Application.Json)
                setBody("{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"placeholder\"}")
            }
            assertError(answer, HttpStatusCode.TooManyRequests, "busy")
            assertEquals(before, files(), "no job file was written for a refused job")
            // When one ends, there is room again.
            gates.first().complete(Unit)
            settled(app, listOf(ids.first()))
            val accepted = client.post("/api/campaigns/$GOLDEN/generations") {
                contentType(ContentType.Application.Json)
                setBody("{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"placeholder\"}")
            }
            val body = accepted.bodyAsText()
            assertEquals(HttpStatusCode.Accepted, accepted.status, body)
            ids += Json.parseToJsonElement(body).jsonObject.getValue("jobId").jsonPrimitive.content
        } finally {
            // The test ends only when the eight gated jobs and the accepted one have ended: the workspace is removed
            // right after it, and a job still writing there would make that removal fail.
            gates.forEach { it.complete(Unit) }
            settled(app, ids)
        }
    }

    @Test
    fun `a front end path with a colon, a backslash or a control character is a 404, never a 500`() = testApplication {
        val app = appWithWeb(frontEnd())
        application { studioModule(app) }

        for (path in listOf("/a:b", "/C:/Windows/win.ini", "/index.html:stream", "/..%5C..%5Cx", "/a%5Cb", "/%00", "/x:/y")) {
            val answer = bare.get(path)
            assertEquals(HttpStatusCode.NotFound, answer.status, "$path: ${answer.bodyAsText().take(120)}")
        }

        assertEquals("<html>front end</html>", bare.get("/index.html").bodyAsText())
    }

    @Test
    fun `a locale that is a reserved or unsafe name is a bad request, not a server error`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val base = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square"

        for (locale in listOf("con", "nul", "aux", "com1")) {
            assertError(client.get("$base/$locale"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.get("$base/$locale/review"), HttpStatusCode.BadRequest, "bad_request")
        }

        assertError(client.get("$base/es-MX/../x"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a request with no Host header, or two, is refused`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        assertError(noHost.get("/api/health"), HttpStatusCode.Forbidden, "forbidden")
        assertError(noHost.get("/api/health") { header(HttpHeaders.Host, "localhost"); header(HttpHeaders.Host, "evil.example") }, HttpStatusCode.Forbidden, "forbidden")
        assertError(noHost.get("/api/health") { header(HttpHeaders.Host, "evil.example"); header(HttpHeaders.Host, "localhost") }, HttpStatusCode.Forbidden, "forbidden")
        assertEquals(HttpStatusCode.OK, noHost.get("/api/health") { header(HttpHeaders.Host, "localhost") }.status)
    }

    @Test
    fun `a request under api that the browser marks as from another page is refused before any picture is drawn, and web files are still served`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val built = client.postJson(
            "/api/campaigns/$GOLDEN/documents/build",
            "{\"keys\":[\"hot-cake-mix/social-square/es-MX\"],\"mode\":\"missing\"}"
        )
        assertEquals(HttpStatusCode.OK, built.status, built.bodyAsText())
        val picture = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/es-MX/render.png?scale=2"

        for (site in listOf("cross-site", "same-site", "Cross-Site")) {
            val refused = bare.get(picture) { header("Sec-Fetch-Site", site); header(HttpHeaders.Origin, "https://evil.example") }
            val error = assertError(refused, HttpStatusCode.Forbidden, "forbidden")
            assertEquals(
                "The studio's data is served only to its own pages.",
                error.getValue("message").toString().trim('"')
            )
        }

        assertError(bare.get("/api/campaigns") { header("Sec-Fetch-Site", "cross-site") }, HttpStatusCode.Forbidden, "forbidden")
        assertError(bare.post("/api/campaigns/summer-refresh/archive") { header("Sec-Fetch-Site", "cross-site"); header(STUDIO_REQUEST_HEADER, "1") }, HttpStatusCode.Forbidden, "forbidden")

        for (site in listOf("same-origin", "none", null)) {
            val answer = bare.get(picture) { if (site != null) header("Sec-Fetch-Site", site) }
            assertEquals(HttpStatusCode.OK, answer.status, "Sec-Fetch-Site: $site")
            assertTrue(answer.readRawBytes().size > 1000)
        }
    }

    @Test
    fun `a web file is served whatever the browser says about the page that linked to it`() = testApplication {
        val app = appWithWeb(frontEnd())
        application { studioModule(app) }

        for (site in listOf("cross-site", "same-site", "same-origin", "none"))
            assertEquals("<html>front end</html>", bare.get("/") { header("Sec-Fetch-Site", site) }.bodyAsText(), site)
    }

    @Test
    fun `a path that can be spelled two ways is a 404 on every route, so the page-origin rule cannot be skipped by the spelling`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val built = client.postJson(
            "/api/campaigns/$GOLDEN/documents/build",
            "{\"keys\":[\"hot-cake-mix/social-square/es-MX\"],\"mode\":\"missing\"}"
        )
        assertEquals(HttpStatusCode.OK, built.status, built.bodyAsText())
        val render = "api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/es-MX/render.png?scale=2"
        val plain = listOf("/api/health", "/$render", "/api/fonts/Inter/400")

        // The plain spellings are answered, with the header that makes them a cross-site request refused (the positive
        // control).
        for (path in plain) {
            assertEquals(HttpStatusCode.OK, bare.get(path).status, path)
            assertError(
                bare.get(path) { header("Sec-Fetch-Site", "cross-site") },
                HttpStatusCode.Forbidden,
                "forbidden"
            )
        }

        val spellings = listOf(
            "//api/health",
            "/api//health",
            "///api/health",
            "/%61pi/health",
            "/api/%68ealth",
            "/%41pi/health",
            "/api/health%2e",
            "/api/%2e/health",
            "//api/fonts/Inter/400",
            "/api//fonts/Inter/400",
            "/api/fonts/Inter/%34%30%30",
            "/./api/health",
            "/x/../api/health",
            "//$render",
            "/api//$render.substring(4)",
            "/%61pi/$render.substring(4)",
            "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/es-MX/render%2epng?scale=2"
        )

        for (path in spellings)
            for (site in listOf(null, "cross-site", "same-site", "same-origin")) {
                val answer = bare.spelled(path, site)
                assertEquals(HttpStatusCode.NotFound, answer.status, "$path with Sec-Fetch-Site $site")
            }

        // An encoded reserved character keeps its meaning and is not refused by this rule (it reaches the route, which
        // rejects the id itself).
        assertError(client.get("/api/campaigns/no%20such"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `a web file path with a doubled slash or a needlessly encoded letter is a 404, and the plain spelling is served`() = testApplication {
        val app = appWithWeb(frontEnd())
        application { studioModule(app) }

        for (path in listOf("//index.html", "/a//index.html", "//", "/%69ndex.html", "/index%2ehtml", "///"))
            assertEquals(HttpStatusCode.NotFound, bare.spelled(path, null).status, path)

        assertEquals("<html>front end</html>", bare.get("/index.html").bodyAsText())
        assertEquals("<html>front end</html>", bare.get("/").bodyAsText())
    }

    @Test
    fun `a request target that does not start with a slash is not a path of this server`() {
        for (target in listOf("api/health", "http://localhost/api/health", "*", "", "a/b", "%2Fapi/health"))
            assertEquals(false, pathIsPlain(target), "target: $target")

        for (target in listOf("/", "/api/health", "/api/campaigns/x/documents/a/b/en/render.png", "/api/campaigns/no%20such", "/index.html", "/api/health/"))
            assertEquals(true, pathIsPlain(target), "target: $target")
    }
}
