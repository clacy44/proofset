package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir

class KeyFileTest {
    @TempDir
    lateinit var dir: Path

    private val name = "GEMINI_API_KEY"
    private val value = KEY_ONE

    private fun file(): Path = dir.resolve("settings").resolve(".env")

    private fun fileWith(bytes: ByteArray): Path = file().also { Files.createDirectories(it.parent); Files.write(it, bytes) }

    private fun fileWith(text: String): Path = fileWith(text.toByteArray(Charsets.UTF_8))

    private fun leftovers(): List<String> = Files.list(file().parent).use { s -> s
        .map { it.fileName.toString() }
        .toList()
        .filter { it.endsWith(".tmp") } }

    @Test
    fun `a missing file, and its folder, are made when a key is saved`() {
        val key = KeyFile(file())
        assertTrue(key.write(name, value))
        assertEquals("$name=$value\n", Files.readString(file()))
        assertEquals(mapOf(name to value), key.read())
    }

    @Test
    fun `every other line keeps its bytes - comments, blank lines, quotes, the bucket, a non-ASCII comment and no final line ending`() {
        val before = "# the studio's settings, with an accent: caf\u00e9\n\nS3_BUCKET=\"my-bucket\"\n  # indented comment\nOPENAI_API_KEY='$KEY_TWO'\n$name=old-value-old-value-old\nS3_PREFIX=proofset".toByteArray(Charsets.UTF_8)
        fileWith(before)
        assertTrue(KeyFile(file()).write(name, value))
        val after = "# the studio's settings, with an accent: caf\u00e9\n\nS3_BUCKET=\"my-bucket\"\n  # indented comment\nOPENAI_API_KEY='$KEY_TWO'\n$name=$value\nS3_PREFIX=proofset".toByteArray(Charsets.UTF_8)
        assertContentEquals(after, Files.readAllBytes(file()))
    }

    @Test
    fun `a line ending that has no final line break gets the file's own break before the new line, and CRLF files stay CRLF`() {
        fileWith("S3_BUCKET=b\r\nS3_PREFIX=p")
        KeyFile(file()).write(name, value)
        assertContentEquals("S3_BUCKET=b\r\nS3_PREFIX=p\r\n$name=$value\r\n".toByteArray(), Files.readAllBytes(file()))
        fileWith("A=1\nB=2")
        KeyFile(file()).write(name, value)
        assertContentEquals("A=1\nB=2\n$name=$value\n".toByteArray(), Files.readAllBytes(file()))
    }

    @Test
    fun `a key is replaced where its line is, with that line's own ending, and duplicates collapse to the first one's place`() {
        fileWith("A=1\r\n$name=old-one-old-one-old-one\r\nB=2\r\n $name = old-two-old-two-old-two \r\nC=3\r\n")
        assertTrue(KeyFile(file()).write(name, value))
        assertContentEquals("A=1\r\n$name=$value\r\nB=2\r\nC=3\r\n".toByteArray(), Files.readAllBytes(file()))
        assertEquals(value, readEnvFile(file())[name])
    }

    @Test
    fun `a commented line for the name is left alone, and saving the value the file already has changes nothing`() {
        fileWith("# $name=a-key-in-a-comment-0123456789\n$name=$value\n")
        assertFalse(KeyFile(file()).write(name, value), "the value is already there")
        assertContentEquals(
            "# $name=a-key-in-a-comment-0123456789\n$name=$value\n".toByteArray(),
            Files.readAllBytes(file())
        )
        fileWith("# $name=a-key-in-a-comment-0123456789\n")
        assertTrue(KeyFile(file()).write(name, value))
        assertContentEquals(
            "# $name=a-key-in-a-comment-0123456789\n$name=$value\n".toByteArray(),
            Files.readAllBytes(file())
        )
    }

    @Test
    fun `removing a key drops every line that sets it and nothing else, and a restart does not bring an earlier value back`() {
        fileWith("A=1\n$name=first-first-first-first\nB=2\n$name=second-second-second-second\n# $name=comment-comment-comment\n")
        assertTrue(KeyFile(file()).write(name, null))
        assertContentEquals("A=1\nB=2\n# $name=comment-comment-comment\n".toByteArray(), Files.readAllBytes(file()))
        assertEquals(null, readEnvFile(file())[name])
    }

    @Test
    fun `removing a key that is not in the file writes nothing, not even for a file that is missing`() {
        assertFalse(KeyFile(file()).write(name, null))
        assertFalse(Files.exists(file()), "no file is made to remove a key from")
        val bytes = "A=1\n".toByteArray()
        fileWith(bytes)
        val modified = Files.getLastModifiedTime(file())
        assertFalse(KeyFile(file()).write(name, null))
        assertContentEquals(bytes, Files.readAllBytes(file()))
        assertEquals(modified, Files.getLastModifiedTime(file()))
    }

    @Test
    fun `values with an equals sign or a number sign read back as written`() {
        for (tricky in listOf("abc=def==ghi=0123456789", "abc#def#ghi#0123456789", "=#=#=#=#=#=#=#=#=#=#=#")) {
            fileWith("A=1\n")
            KeyFile(file()).write(name, tricky)
            assertEquals(tricky, readEnvFile(file())[name])
        }
    }

    @Test
    fun `a file that is not UTF-8 text is refused and left as it was`() {
        val bytes = byteArrayOf(0x41, 0x3d, 0x31, 0x0a, 0xff.toByte(), 0xfe.toByte(), 0x0a)
        fileWith(bytes)
        val refusal = assertFailsWith<KeyFileException> { KeyFile(file()).write(name, value) }
        assertTrue(refusal.notText)
        assertContentEquals(bytes, Files.readAllBytes(file()))
        assertEquals(emptyList(), leftovers())
    }

    @Test
    fun `a file that starts with a byte-order mark gets a line the reader finds`() {
        fileWith("\uFEFF$name=hidden-hidden-hidden-hidden\nA=1\n")
        KeyFile(file()).write(name, value)
        assertEquals(value, readEnvFile(file())[name], "the line the reader sees is the new one")
        assertTrue(
            Files.readString(file()).startsWith("\uFEFF$name=hidden"),
            "the first line, which the reader cannot see, is not touched"
        )
    }

    @Test
    fun `no temporary file is left after a write or after a move that fails, and the file is as it was after the failure`() {
        fileWith("A=1\n")
        KeyFile(file()).write(name, value)
        assertEquals(emptyList(), leftovers())
        val before = Files.readAllBytes(file())
        val failing = KeyFile(file()) { _, _ -> throw IOException("the move failed while moving $value") }
        val refusal = assertFailsWith<KeyFileException> { failing.write(name, KEY_TWO) }
        assertFalse(refusal.notText)
        assertFalse(
            (refusal.message.orEmpty() + refusal.reason).contains(KEY_TWO),
            "the failure carries no part of the value"
        )
        assertFalse((refusal.message.orEmpty() + refusal.reason).contains(value))
        assertContentEquals(before, Files.readAllBytes(file()))
        assertEquals(emptyList(), leftovers())
    }

    @Test
    fun `a temporary file left by an interrupted write is removed when the store opens, and a file that is not one is not`() {
        fileWith("A=1\n")
        val stale = file().resolveSibling(".env.0a1b2c3d.tmp").also { Files.writeString(it, "$name=$value\n") }
        val other = file().resolveSibling(".env.backup").also { Files.writeString(it, "keep") }
        val notHex = file().resolveSibling(".env.xyz.tmp").also { Files.writeString(it, "keep") }
        KeyStore(KeyFile(file()), emptyMap(), null)
        assertFalse(Files.exists(stale))
        assertTrue(Files.exists(other) && Files.exists(notHex))
    }

    @Test
    fun `a new file is private to its owner where the file system has permissions, and a replaced file keeps its own`() {
        assumeTrue(
            "posix" in file().fileSystem.supportedFileAttributeViews(),
            "this file system has no POSIX permissions"
        )
        KeyFile(file()).write(name, value)
        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(file()))
        Files.setPosixFilePermissions(file(), PosixFilePermissions.fromString("rw-r-----"))
        KeyFile(file()).write(name, KEY_TWO)
        assertEquals(PosixFilePermissions.fromString("rw-r-----"), Files.getPosixFilePermissions(file()))
    }
}
