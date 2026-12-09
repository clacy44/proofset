package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.SubjectRateLimited
import io.github.clacy44.creative.pipeline.generate.SubjectUnusable
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

/** The workspace's answers about where the product is in a photograph, one small file per photograph. */
class SubjectStoreTest {
    @TempDir
    lateinit var dir: Path

    private val photograph = ByteArray(300) { (it * 13 + 5).toByte() }
    private val other = photograph.copyOf().also { it[10] = (it[10] + 1).toByte() }
    private fun store() = SubjectStore(Workspace(dir.resolve("workspace")))
    private fun fileOf(bytes: ByteArray): Path = dir.resolve(
        "workspace/layouts/subjects/" + photographDigest(bytes) + ".json"
    )

    @Test
    fun `the digest is the lower-case SHA-256 of the bytes`() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", photographDigest(ByteArray(0)))
        assertEquals(64, photographDigest(photograph).length)
        assertNotEquals(photographDigest(other), photographDigest(photograph))
    }

    @Test
    fun `a found box is stored and read again for the same bytes, and the call's facts are not part of it`() {
        val store = store()
        assertNull(store.read(photograph))
        assertTrue(
            store.write(
                photograph,
                SubjectFound(Frac(0.1, 0.2, 0.4, 0.6), LayoutCallFacts(status = "completed", inputTokens = 5)),
                "gemini",
                "some-model"
            )
        )
        assertEquals(SubjectFound(Frac(0.1, 0.2, 0.4, 0.6)), store.read(photograph))
        assertEquals(
            SubjectFound(Frac(0.1, 0.2, 0.4, 0.6)),
            SubjectStore(Workspace(dir.resolve("workspace"))).read(photograph),
            "a new store over the same folder reads it"
        )
    }

    @Test
    fun `not found is stored and read again`() {
        val store = store()
        assertTrue(store.write(photograph, SubjectNotFound(), "gemini", "some-model"))
        assertEquals(SubjectNotFound(), store.read(photograph))
    }

    @Test
    fun `other bytes are a miss, even one byte apart`() {
        val store = store()
        store.write(photograph, SubjectNotFound(), "gemini", "some-model")
        assertNull(store.read(other))
        assertNull(store.read(ByteArray(0)))
    }

    @Test
    fun `only found and not found are written`() {
        val store = store()

        for (result in listOf(SubjectUnusable("cut off"), SubjectFailed("it failed"), SubjectRateLimited())) {
            assertFalse(store.write(photograph, result, "gemini", "some-model"), result.toString())
            assertFalse(Files.exists(fileOf(photograph)))
        }

        assertFalse(Files.exists(dir.resolve("workspace/layouts/subjects")) && Files.list(dir.resolve("workspace/layouts/subjects")).use { it.findAny().isPresent })
    }

    @Test
    fun `a found box that is the whole photograph or not finite is not written, and write does not throw`() {
        val store = store()
        assertFalse(store.write(photograph, SubjectFound(Frac(0.0, 0.0, 1.0, 1.0)), "gemini", "m"))
        assertFalse(Files.exists(fileOf(photograph)))
        assertFalse(store.write(photograph, SubjectFound(Frac(Double.NaN, 0.1, 0.4, 0.6)), "gemini", "m"))
        assertFalse(Files.exists(fileOf(photograph)))
    }

    @Test
    fun `the file's keys are the outcome, the box, the provider, the model and the date, and nothing of the photograph`() {
        val store = store()
        store.write(photograph, SubjectFound(Frac(0.1, 0.2, 0.4, 0.6)), "gemini", "some-model")
        val text = Files.readString(fileOf(photograph))
        val found = Json.parseToJsonElement(text).jsonObject
        assertEquals(setOf("outcome", "box", "provider", "model", "date"), found.keys)
        assertEquals("found", found.getValue("outcome").toString().trim('"'))
        assertEquals(listOf(200, 100, 800, 500), found.getValue("box").jsonArray.map { it.toString().toInt() })
        assertEquals("gemini", found.getValue("provider").toString().trim('"'))
        assertEquals("some-model", found.getValue("model").toString().trim('"'))
        assertTrue(
            Regex("\"\\d{4}-\\d\\d-\\d\\dT[^\"]+Z\"").matches(found.getValue("date").toString()),
            found.getValue("date").toString()
        )
        assertFalse(Base64.getEncoder().encodeToString(photograph).take(24) in text)

        store.write(other, SubjectNotFound(), "gemini", "some-model")
        val none = Json.parseToJsonElement(Files.readString(fileOf(other))).jsonObject
        assertEquals(setOf("outcome", "provider", "model", "date"), none.keys)
        assertEquals("notFound", none.getValue("outcome").toString().trim('"'))
        assertTrue(text.length < 400)
    }

    @Test
    fun `a file that is missing, empty, not JSON, of another shape, with an unexpected key or with a box that fails the checks is a miss`() {
        val store = store()
        val path = fileOf(photograph)
        Files.createDirectories(path.parent)
        val good = """{"outcome":"found","box":[200,100,800,500],"provider":"g","model":"m","date":"2026-12-06T00:00:00Z"}"""
        Files.writeString(path, good)
        assertEquals(SubjectFound(Frac(0.1, 0.2, 0.4, 0.6)), store.read(photograph))

        for (text in listOf(
            "",
            "{",
            "not json",
            "[]",
            "null",
            "{}",
            "\"found\"",
            good.replace("\"found\"", "\"seen\""),
            good.replace("\"found\"", "1"),
            good.dropLast(1) + ""","extra":1}""",
            good.replace("[200,100,800,500]", "[200,100,800]"),
            good.replace("[200,100,800,500]", "[200,100,800,500,1]"),
            good.replace("[200,100,800,500]", "[800,100,200,500]"),
            good.replace("[200,100,800,500]", "[200,100,800,1001]"),
            good.replace("[200,100,800,500]", "[0,0,10,10]"),
            good.replace("[200,100,800,500]", "[0200,100,800,500]"),
            good.replace("[200,100,800,500]", "[0,0,1000,1000]"),
            good.replace("[200,100,800,500]", "[200,100.5,800,500]"),
            good.replace("[200,100,800,500]", "[200,\"100\",800,500]"),
            good.replace("\"box\":[200,100,800,500],", ""),
            good.replace("\"found\"", "\"notFound\""),
            good.replace("\"provider\":\"g\",", ""),
            "[".repeat(20000),
            "x".repeat(5000)
        )) {
            Files.writeString(path, text)
            assertNull(store.read(photograph), text.take(60))
        }

        Files.write(path, byteArrayOf(0x7b, -1, -2, 0x7d))
        assertNull(store.read(photograph))
        Files.delete(path)
        Files.createDirectory(path)
        assertNull(store.read(photograph), "a folder where the file belongs")
    }

    @Test
    fun `a miss is asked again, a malformed file is replaced by the next answer`() {
        val store = store()
        val path = fileOf(photograph)
        Files.createDirectories(path.parent)
        Files.writeString(path, "garbage")
        assertNull(store.read(photograph))
        assertTrue(store.write(photograph, SubjectNotFound(), "gemini", "m"))
        assertEquals(SubjectNotFound(), store.read(photograph))
    }

    @Test
    fun `the layouts folder lists no made layout for the answers`() {
        val ws = Workspace(dir.resolve("workspace"))
        SubjectStore(ws).write(photograph, SubjectNotFound(), "gemini", "m")
        assertEquals(emptyList(), LayoutStore(ws).ids())
    }
}
