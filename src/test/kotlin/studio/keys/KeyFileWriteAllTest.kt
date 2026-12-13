package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import io.github.clacy44.creative.studio.workspace.replaceFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class KeyFileWriteAllTest {
    @TempDir
    lateinit var dir: Path

    private fun file(): Path = dir.resolve("settings").resolve(".env")

    private fun fileWith(text: String): Path = file().also {
        Files.createDirectories(it.parent)
        Files.write(it, text.toByteArray(Charsets.UTF_8))
    }

    @Test
    fun `several names are set, replaced and removed in one move and every other line keeps its bytes`() {
        fileWith("# note\r\nA=1\r\nFIRST=old\r\nB=2\r\nSECOND=old\r\nTHIRD=old")
        val moves = mutableListOf<Path>()
        val key = KeyFile(file()) { from, to ->
            moves.add(to)
            replaceFile(from, to)
        }

        assertTrue(key.writeAll(linkedMapOf("FIRST" to "one", "SECOND" to null, "FOURTH" to "four")))

        assertEquals(1, moves.size, "one move for all the names")
        assertContentEquals("# note\r\nA=1\r\nFIRST=one\r\nB=2\r\nTHIRD=old\r\nFOURTH=four\r\n".toByteArray(), Files.readAllBytes(file()))
        assertEquals(mapOf("A" to "1", "FIRST" to "one", "B" to "2", "THIRD" to "old", "FOURTH" to "four"), key.read())
    }

    @Test
    fun `a change that changes nothing writes nothing, and write is a change of one name`() {
        fileWith("A=1\nB=2\n")
        var moves = 0
        val key = KeyFile(file()) { from, to ->
            moves++
            replaceFile(from, to)
        }

        assertFalse(key.writeAll(mapOf("A" to "1", "C" to null)))
        assertFalse(key.writeAll(emptyMap()))
        assertEquals(0, moves)

        assertTrue(key.write("C", "3"))
        assertContentEquals("A=1\nB=2\nC=3\n".toByteArray(), Files.readAllBytes(file()))
        assertEquals(1, moves)
    }

    @Test
    fun `a move that fails leaves none of the names changed and no temporary file`() {
        fileWith("A=1\n")
        val before = Files.readAllBytes(file())
        val key = KeyFile(file()) { _, _ -> throw IOException("the move failed") }

        val e = assertFailsWith<KeyFileException> { key.writeAll(mapOf("A" to "2", "B" to "3")) }

        assertFalse(e.notText)
        assertContentEquals(before, Files.readAllBytes(file()))
        assertEquals(mapOf("A" to "1"), readEnvFile(file()))
        assertEquals(emptyList(), Files.list(file().parent).use { names -> names.map { it.fileName.toString() }.toList().filter { it.endsWith(".tmp") } })
    }

    @Test
    fun `a name that is not upper-case letters, digits and underscores, or a value with a control character, is refused before any byte is written`() {
        fileWith("A=1\n")
        val before = Files.readAllBytes(file())
        val key = KeyFile(file())

        for (name in listOf("a", "A B", "A=B", "", "A\n", "A#", "A\u0000", " A"))
            assertEquals("BadChange", assertFailsWith<KeyFileException> { key.writeAll(mapOf(name to "x")) }.reason, "name ${name.length}")

        for (char in listOf('\n', '\r', '\t', '\u0000', '\u007f', '\u001f'))
            for (value in listOf("x${char}y", "x${char}C=3")) {
                val e = assertFailsWith<KeyFileException> { key.writeAll(mapOf("A" to "2", "B" to value)) }

                assertFalse(e.notText)
                assertEquals("BadChange", e.reason)
            }

        assertContentEquals(before, Files.readAllBytes(file()))
        assertEquals(emptyList(), Files.list(file().parent).use { names -> names.map { it.fileName.toString() }.toList().filter { it.endsWith(".tmp") } })
        assertTrue(key.writeAll(mapOf("A" to "2", "B" to "x y")), "control: the same names with plain values are written")
        assertContentEquals("A=2\nB=x y\n".toByteArray(), Files.readAllBytes(file()))
    }
}
