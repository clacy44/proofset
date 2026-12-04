package io.github.clacy44.creative

import com.github.ajalt.clikt.testing.test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class MainTest {
    @TempDir
    lateinit var dir: Path

    private fun run(brief: String) =
        CreativePipelineCommand().test("--brief", brief, "--generator", "placeholder", "--out", dir.resolve("output").toString())

    private fun writeBrief(text: String): String = dir.resolve("brief.json").also { Files.writeString(it, text) }.toString()

    @Test
    fun `the example brief exits 0 and writes the HTML report`() {
        val result = run("examples/brief.json")
        assertEquals(0, result.statusCode)
        assertTrue(Files.exists(dir.resolve("output/summer-refresh/report.html")))
    }

    @Test
    fun `an s3 location that names no bucket exits 2 and mentions the storage location`() {
        val result = CreativePipelineCommand().test(
            "--brief", "examples/brief.json", "--generator", "placeholder", "--out", "s3://",
        )
        assertEquals(2, result.statusCode)
        assertContains(result.stderr, "storage location")
    }

    @Test
    fun `a missing --brief is a usage error with a non-zero exit code`() {
        val result = CreativePipelineCommand().test("--out", dir.toString())
        assertNotEquals(0, result.statusCode)
        assertContains(result.stderr, "--brief")
    }

    @Test
    fun `an invalid brief exits 2 and prints every problem`() {
        val brief = """
            {"campaignId": "Bad Id", "market": {"region": "Mexico", "locale": "es-MX"}, "audience": "Adults", "message": " ",
             "products": [{"id": "a", "name": "A", "description": "First"}]}
        """.trimIndent()
        val result = run(writeBrief(brief))
        assertEquals(2, result.statusCode)
        assertContains(result.stderr, "campaignId must be")
        assertContains(result.stderr, "message must not be blank")
        assertContains(result.stderr, "at least two products")
    }

    @Test
    fun `a brief whose message cannot fit exits 1`() {
        val brief = Files.readString(Path.of("examples/brief.json"))
            .replace("Refresh your everyday", "refresh ".repeat(60).trim())
        val result = run(writeBrief(brief))
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "failure:")
    }

    @Test
    fun `a brief with a prohibited word exits 2`() {
        val brief = Files.readString(Path.of("examples/brief.json")).replace("Refresh your everyday", "Free refreshment")
        val result = run(writeBrief(brief))
        assertEquals(2, result.statusCode)
        assertContains(result.stdout, "legal flag")
    }
}
