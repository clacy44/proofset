package io.github.clacy44.creative.studio

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class ServerTest {
    @TempDir
    lateinit var dir: Path

    private fun app(web: Path? = null) = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, web, dir.resolve("examples")),
        emptyMap()
    )

    private fun frontEnd(): Path {
        val web = dir.resolve("web")
        Files.createDirectories(web)
        Files.writeString(web.resolve("index.html"), "<html>front end</html>")
        return web
    }

    @Test
    fun `health says ok with the version`() = testApplication {
        application { studioModule(app()) }
        val response = client.get("/api/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("""{"ok":true,"version":"dev"}""", response.bodyAsText())
    }

    @Test
    fun `an unknown API path is a JSON 404 in the error envelope, not the front end`() = testApplication {
        val web = frontEnd()
        application { studioModule(app(web)) }
        val response = client.get("/api/nope/at/all")
        assertEquals(HttpStatusCode.NotFound, response.status)
        assertTrue(response.bodyAsText().startsWith("""{"error":{"code":"not_found","message":"""))
    }

    @Test
    fun `the front end is served with a fallback to index html for client routes`() = testApplication {
        val web = frontEnd()
        application { studioModule(app(web)) }
        assertEquals("<html>front end</html>", client.get("/").bodyAsText())
        assertEquals("<html>front end</html>", client.get("/campaigns/golden-mornings").bodyAsText())
    }

    @Test
    fun `a missing front end folder leaves the API working`() = testApplication {
        application { studioModule(app(dir.resolve("not-built"))) }
        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/").status)
    }

    @Test
    fun `a wrong method on health is an error answer, not a crash`() = testApplication {
        application { studioModule(app()) }
        val response = client.post("/api/health")
        assertTrue(response.status.value in 400..499, "status was ${response.status}")
    }

    @Test
    fun `the command line parses flags and rejects mistakes`() {
        val c = parseStudioArgs(arrayOf("--port", "8081", "--workspace=ws", "--web", "dist"))
        assertEquals(8081, c.port)
        assertEquals(Path.of("ws"), c.workspace)
        assertEquals(Path.of("dist"), c.web)
        assertEquals(Path.of("examples"), c.examples)
        assertEquals(DEFAULT_PORT, parseStudioArgs(emptyArray()).port)
        assertEquals(null, parseStudioArgs(emptyArray()).web)
        listOf(arrayOf("--port", "abc"), arrayOf("--port", "70000"), arrayOf("--bogus"), arrayOf("--port")).forEach { args ->
            assertFailsWith<StudioUsageException> { parseStudioArgs(args) }
        }
    }

    @Test
    fun `the local switch takes no value and is off without it`() {
        assertTrue(parseStudioArgs(arrayOf("--local", "--port", "8081")).localOnly)
        assertTrue(parseStudioArgs(arrayOf("--port=8081", "--local")).localOnly)
        assertFalse(parseStudioArgs(arrayOf("--port", "8081")).localOnly)
        assertFalse(parseStudioArgs(emptyArray()).localOnly)
        assertFailsWith<StudioUsageException> { parseStudioArgs(arrayOf("--local=yes")) }
    }

    @Test
    fun `the defaults given to the parser are used until a flag names another folder`() {
        val examples = Path.of("/x/examples")
        val web = Path.of("/x/dist")
        val defaults = parseStudioArgs(emptyArray(), examples, web)
        assertEquals(examples, defaults.examples)
        assertEquals(web, defaults.web)
        val flagged = parseStudioArgs(arrayOf("--examples", "mine", "--web=pages"), examples, web)
        assertEquals(Path.of("mine"), flagged.examples)
        assertEquals(Path.of("pages"), flagged.web)
    }

    @Test
    fun `the server listens on the loopback address only`() {
        assertEquals("127.0.0.1", LOOPBACK_HOST)
    }
}
