package io.github.clacy44.creative.studio.font.store

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.font.model.AddedFont
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.WorkspaceMirror
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

private fun record(id: String, family: String = "Marble", weight: Int = 500) = AddedFont(
    id = id,
    family = family,
    weight = weight,
    italic = false,
    sha256 = "a".repeat(64),
    bytes = 4,
    addedAt = "2026-01-01T00:00:00Z",
    rightsConfirmed = true
)

class FontStoreTest {
    @TempDir
    lateinit var dir: Path

    private val bucket = RecordingStore(MemoryObjectStore())

    private fun store() = FontStore(Workspace(dir.resolve("workspace"), WorkspaceMirror(bucket, "fonts-test")))

    private fun files(folder: Path) = Files.list(folder).use { s -> s.map { it.fileName.toString() }.sorted().toList() }

    @Test
    fun `a font is stored under its own id and listed in the index beside it, for the studio and for a brand kit`() {
        val store = store()
        val studio = record("font_aaaaaaaaaaaa")
        val kit = record("font_bbbbbbbbbbbb", "Quartz", 400)

        store.add(FontScope.Studio, studio, byteArrayOf(1, 2, 3, 4))
        store.add(FontScope.Kit("larkwell"), kit, byteArrayOf(5, 6, 7, 8))

        assertEquals(listOf("font_aaaaaaaaaaaa.ttf", "fonts.json"), files(dir.resolve("workspace/fonts")))
        assertEquals(listOf("font_bbbbbbbbbbbb.ttf", "fonts.json"), files(dir.resolve("workspace/brands/larkwell/fonts")))
        assertEquals(listOf(studio), store.index(FontScope.Studio))
        assertEquals(listOf(kit), store.index(FontScope.Kit("larkwell")))
        assertContentEquals(byteArrayOf(5, 6, 7, 8), store.readFile(FontScope.Kit("larkwell"), "font_bbbbbbbbbbbb"))
        assertEquals(listOf("larkwell"), store.kitsWithFonts())
    }

    @Test
    fun `a scope with no fonts has an empty index and no file to read`() {
        val store = store()
        assertEquals(emptyList(), store.index(FontScope.Studio))
        assertEquals(emptyList(), store.index(FontScope.Kit("nobody")))
        assertNull(store.readFile(FontScope.Studio, "font_aaaaaaaaaaaa"))
        assertEquals(emptyList(), store.kitsWithFonts())
    }

    @Test
    fun `an add writes the file and then the index, and a removal rewrites the index and then deletes the file`() {
        val store = store()
        val font = record("font_aaaaaaaaaaaa")

        store.add(FontScope.Studio, font, byteArrayOf(1, 2, 3, 4))
        assertEquals(listOf("put fonts-test/fonts/font_aaaaaaaaaaaa.ttf", "put fonts-test/fonts/fonts.json"), bucket.calls.toList())

        bucket.calls.clear()
        store.writeIndex(FontScope.Studio, emptyList())
        store.deleteFile(FontScope.Studio, font.id)

        assertEquals(listOf("put fonts-test/fonts/fonts.json", "delete fonts-test/fonts/font_aaaaaaaaaaaa.ttf"), bucket.calls.toList())
        assertEquals(listOf("fonts.json"), files(dir.resolve("workspace/fonts")))
        assertEquals(emptyList(), store.index(FontScope.Studio))
    }

    @Test
    fun `a file that is already stored is never written over`() {
        val store = store()
        store.add(FontScope.Studio, record("font_aaaaaaaaaaaa"), byteArrayOf(1, 2, 3, 4))

        assertFailsWith<FileAlreadyExistsException> { store.add(FontScope.Studio, record("font_aaaaaaaaaaaa", "Other"), byteArrayOf(9)) }
        assertContentEquals(byteArrayOf(1, 2, 3, 4), store.readFile(FontScope.Studio, "font_aaaaaaaaaaaa"))
        assertEquals(listOf("Marble"), store.index(FontScope.Studio).map { it.family })
    }

    @Test
    fun `a path that leaves the workspace is refused`() {
        val store = store()
        assertFailsWith<UnsafePathException> { store.fileOf(FontScope.Kit(".."), "font_aaaaaaaaaaaa") }
        assertFailsWith<UnsafePathException> { store.fileOf(FontScope.Studio, "../font_aaaaaaaaaaaa") }
        assertFailsWith<UnsafePathException> { store.indexFile(FontScope.Kit("a/b")) }
    }

    @Test
    fun `the bucket holds the same objects as the folder`() {
        val store = store()
        store.add(FontScope.Kit("larkwell"), record("font_aaaaaaaaaaaa"), byteArrayOf(1, 2, 3, 4))

        val inFolder = Files.walk(dir.resolve("workspace")).use { s -> s.filter { Files.isRegularFile(it) }.toList() }
            .map { dir.resolve("workspace").relativize(it).joinToString("/") { part -> part.toString() } }
            .sorted()
        val inBucket = (bucket.list("fonts-test/")).map { it.key.removePrefix("fonts-test/") }.sorted()

        assertEquals(listOf("brands/larkwell/fonts/font_aaaaaaaaaaaa.ttf", "brands/larkwell/fonts/fonts.json"), inFolder)
        assertEquals(inFolder, inBucket)
        assertTrue(bucket.exists("fonts-test/brands/larkwell/fonts/font_aaaaaaaaaaaa.ttf"))
        assertFalse(bucket.exists("fonts-test/fonts/fonts.json"))
    }
}
