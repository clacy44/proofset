package io.github.clacy44.creative.pipeline.storage

import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.test.*

class LocalStorageTest {
    @TempDir
    lateinit var dir: Path

    private val bytes = byteArrayOf(1, 2, 3)

    private fun storage() = LocalStorage(dir)

    @Test
    fun `write then read returns the same bytes`() {
        storage().write("hero.png", bytes)
        assertContentEquals(bytes, storage().read("hero.png"))
    }

    @Test
    fun `exists is false before a write and true after`() {
        assertFalse(storage().exists("hero.png"))
        storage().write("hero.png", bytes)
        assertTrue(storage().exists("hero.png"))
    }

    @Test
    fun `a nested key creates its folders`() {
        storage().write("citrus/hero.png", bytes)
        assertTrue(Files.isRegularFile(dir.resolve("citrus/hero.png")))
    }

    @Test
    fun `write replaces existing content`() {
        storage().write("hero.png", bytes)
        storage().write("hero.png", byteArrayOf(9))
        assertContentEquals(byteArrayOf(9), storage().read("hero.png"))
    }

    @Test
    fun `read of a missing key throws NoSuchFileException`() {
        assertFailsWith<NoSuchFileException> { storage().read("missing.png") }
    }

    private fun assertRejectedByAllOperations(key: String) {
        assertFailsWith<IllegalArgumentException> { storage().exists(key) }
        assertFailsWith<IllegalArgumentException> { storage().read(key) }
        assertFailsWith<IllegalArgumentException> { storage().write(key, bytes) }
    }

    @Test
    fun `a key that climbs out of the folder is rejected`() = assertRejectedByAllOperations("../x")

    @Test
    fun `a key that climbs out after a folder is rejected`() = assertRejectedByAllOperations("a/../../x")

    @Test
    fun `a blank key is rejected`() = assertRejectedByAllOperations("")

    @Test
    fun `a whitespace key is rejected`() = assertRejectedByAllOperations("   ")

    @Test
    fun `a folder is not reported as existing`() {
        storage().write("citrus/hero.png", bytes)
        assertFalse(storage().exists("citrus"))
    }

    @Test
    fun `locationOf is the absolute path of the key inside the root`() {
        assertEquals(
            dir.resolve("citrus/hero.png").toAbsolutePath().toString(),
            storage().locationOf("citrus/hero.png")
        )
    }

    @Test
    fun `an absolute key is rejected`() = assertRejectedByAllOperations(dir.resolve("x").toAbsolutePath().toString())
}
