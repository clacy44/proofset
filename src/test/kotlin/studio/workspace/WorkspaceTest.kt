package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.studio.store.UnsafePathException
import io.github.clacy44.creative.studio.store.Workspace
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.junit.jupiter.api.io.TempDir

@Serializable
private data class Sample(
    val name: String,
    val n: Int = 1,
    val note: String? = null
)

class WorkspaceTest {
    @TempDir
    lateinit var dir: Path

    private fun ws() = Workspace(dir.resolve("workspace"))

    private fun assertUnsafe(vararg segments: String) {
        assertFailsWith<UnsafePathException>("${segments.toList()} should be rejected") { ws().resolve(*segments) }
    }

    @Test
    fun `resolve joins plain names under the root`() {
        val w = ws()
        assertEquals(
            w.root.resolve("campaigns").resolve("golden-mornings").resolve("brief.json"),
            w.resolve("campaigns", "golden-mornings", "brief.json")
        )
        assertTrue(w.resolve("assets", "ast_k2m9q4x1c8p7", "original.png").startsWith(w.root))
        assertTrue(w.resolve("campaigns", "c", "documents", "p", "story", "es-MX.json").startsWith(w.root))
    }

    @Test
    fun `dot dot is rejected`() {
        assertUnsafe("..")
        assertUnsafe("campaigns", "..", "x")
        assertUnsafe("..", "outside")
        assertUnsafe(".")
    }

    @Test
    fun `a segment with a separator is rejected, so a dot dot in the middle cannot be smuggled in one piece`() {
        assertUnsafe("a/../b")
        assertUnsafe("a/b")
        assertUnsafe("a\\b")
        assertUnsafe("..\\x")
    }

    @Test
    fun `absolute paths and drive paths are rejected`() {
        assertUnsafe("/etc/passwd")
        assertUnsafe("/")
        assertUnsafe("C:\\x")
        assertUnsafe("C:/x")
        assertUnsafe("C:")
        assertUnsafe("\\\\server\\share")
    }

    @Test
    fun `Windows device names are rejected in any case and with an extension`() {
        listOf("con", "CON", "nul", "Nul", "prn", "aux", "com1", "COM9", "lpt1", "lpt9", "con.txt", "nul.json").forEach { assertUnsafe(it) }
        assertEquals(ws().root.resolve("console"), ws().resolve("console"))
        assertEquals(ws().root.resolve("com10"), ws().resolve("com10"))
    }

    @Test
    fun `a trailing dot or a leading dot is rejected`() {
        assertUnsafe("name.")
        assertUnsafe("brief.json.")
        assertUnsafe(".hidden")
        assertUnsafe("..hidden")
    }

    @Test
    fun `empty, blank, control and other awkward names are rejected`() {
        listOf(
            "",
            " ",
            "a b",
            "a\u0000b",
            "a\nb",
            "a:b",
            "a*b",
            "a?b",
            "a<b",
            "a>b",
            "a|b",
            "a\"b",
            "a\u00e9b",
            "x".repeat(101)
        ).forEach { assertUnsafe(it) }
    }

    @Test
    fun `the root itself is not a valid result`() {
        assertFailsWith<UnsafePathException> { ws().resolve() }
    }

    @Test
    fun `the folder layout helpers follow F1`() {
        val w = ws()
        assertEquals(w.resolve("brands", "larkwell"), w.brandDir("larkwell"))
        assertEquals(
            w.resolve("campaigns", "c", "documents", "p", "story", "en.json"),
            w.documentFile("c", "p", "story", "en")
        )
        assertEquals(w.resolve("jobs", "job_abcdefghij12.json"), w.jobFile("job_abcdefghij12"))
        assertFailsWith<UnsafePathException> { w.campaignDir("../x") }
    }

    @Test
    fun `writeJsonAtomic creates folders, writes, and replaces without leaving a temporary file`() {
        val w = ws()
        val file = w.resolve("campaigns", "c", "campaign.json")
        w.writeJsonAtomic(file, Sample("one"))
        assertEquals(Sample("one"), w.readJson<Sample>(file))
        w.writeJsonAtomic(file, Sample("two", n = 2, note = "x"))
        assertEquals(Sample("two", 2, "x"), w.readJson<Sample>(file))
        assertEquals(
            listOf("campaign.json"),
            Files.list(file.parent).use { s -> s.map { it.fileName.toString() }.toList() }
        )
    }

    @Test
    fun `readJson of a missing file is null, of a bad file is an error`() {
        val w = ws()
        assertNull(w.readJson<Sample>(w.resolve("nothing.json")))
        val bad = w.resolve("bad.json")
        Files.createDirectories(bad.parent)
        Files.writeString(bad, "{ not json")
        assertFailsWith<SerializationException> { w.readJson<Sample>(bad) }
    }

    @Test
    fun `readJson and writeJsonAtomic refuse a path outside the root`() {
        val w = ws()
        val outside = dir.resolve("elsewhere.json")
        assertFailsWith<UnsafePathException> { w.writeJsonAtomic(outside, Sample("x")) }
        assertFailsWith<UnsafePathException> { w.readJson<Sample>(outside) }
        assertFailsWith<UnsafePathException> { w.readJson<Sample>(w.root) }
        assertFalse(Files.exists(outside))
    }

    @Test
    fun `a move that fails is retried three times, 50 ms apart, and then succeeds`() {
        var calls = 0
        val w = Workspace(dir.resolve("workspace")) { from, to ->
            if (++calls <= 3) throw IOException("the file is in use")
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
        val started = System.nanoTime()
        w.writeJsonAtomic(w.resolve("a.json"), Sample("a"))
        val ms = (System.nanoTime() - started) / 1_000_000
        assertEquals(4, calls)
        assertTrue(ms >= 140, "three waits of 50 ms, took $ms ms")
        assertEquals(Sample("a"), w.readJson<Sample>(w.resolve("a.json")))
    }

    @Test
    fun `a move that keeps failing throws and leaves no temporary file`() {
        var calls = 0
        val w = Workspace(dir.resolve("workspace")) { _, _ -> calls++; throw IOException("locked") }
        val file = w.resolve("a.json")
        assertFailsWith<IOException> { w.writeJsonAtomic(file, Sample("a")) }
        assertEquals(4, calls)
        assertFalse(Files.exists(file))
        assertEquals(emptyList(), Files.list(file.parent).use { it.toList() })
    }

    @Test
    fun `the longest path with 64 character ids can be written and read`() {
        val w = ws()
        val id = { c: Char -> c.toString().repeat(64) }
        val longest = listOf(
            w.documentFile(id('a'), id('b'), id('c'), "es-MX"),
            w.reviewFile(id('a'), id('b'), id('c'), "es-MX"),
            w.runDir(id('a'), "run_abcdefghij12").resolve("report.json"),
            w.exportDir(id('a'), "exp_abcdefghij12").resolve(id('a') + "-exp_abcdefghij12.zip")
        ).maxBy { it.toString().length }
        println("longest workspace path under a temp folder: ${longest.toString().length} characters (relative to the root: ${w.root.relativize(longest).toString().length})")
        w.writeJsonAtomic(longest, Sample("deep"))
        assertEquals(Sample("deep"), w.readJson<Sample>(longest))
    }

    @Test
    fun `one campaign lock is shared by name and different campaigns do not block each other`() = runBlocking {
        val w = ws()
        assertTrue(w.campaignLock("a") === w.campaignLock("a"))
        assertFalse(w.campaignLock("a") === w.campaignLock("b"))
        w.withCampaignLock("a") {
            assertTrue(w.campaignLock("a").isLocked)
            assertFalse(w.campaignLock("b").isLocked)
        }
        assertFalse(w.campaignLock("a").isLocked)
    }
}
