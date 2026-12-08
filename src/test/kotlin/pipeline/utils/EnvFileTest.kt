package io.github.clacy44.creative.pipeline.utils

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class EnvFileTest {
    @TempDir
    lateinit var dir: Path

    private fun envFile(text: String): Path = dir.resolve(".env").also { Files.writeString(it, text) }

    @Test
    fun `a file that does not exist gives no settings`() {
        assertTrue(readEnvFile(dir.resolve("missing.env")).isEmpty())
    }

    @Test
    fun `NAME=value lines are read`() {
        val settings = readEnvFile(envFile("A=1\nB=two\n"))
        assertEquals(mapOf("A" to "1", "B" to "two"), settings)
    }

    @Test
    fun `blank lines and lines starting with a hash are skipped`() {
        val settings = readEnvFile(envFile("# a comment\n\n   \nA=1\n  # indented comment\n"))
        assertEquals(mapOf("A" to "1"), settings)
    }

    @Test
    fun `spaces around names and values are trimmed`() {
        assertEquals(mapOf("A" to "1"), readEnvFile(envFile("  A  =  1  \n")))
    }

    @Test
    fun `a value in double quotes loses the quotes`() {
        assertEquals(mapOf("A" to "hello world"), readEnvFile(envFile("A=\"hello world\"\n")))
    }

    @Test
    fun `a value in single quotes loses the quotes`() {
        assertEquals(mapOf("A" to "hello world"), readEnvFile(envFile("A='hello world'\n")))
    }

    @Test
    fun `only the first equals sign splits so a value may contain one`() {
        assertEquals(mapOf("A" to "x=y=z"), readEnvFile(envFile("A=x=y=z\n")))
    }

    @Test
    fun `a line with no equals sign is ignored`() {
        assertEquals(mapOf("B" to "2"), readEnvFile(envFile("just some words\nB=2\n")))
    }

    @Test
    fun `when a name appears twice the later line wins`() {
        assertEquals(mapOf("A" to "second"), readEnvFile(envFile("A=first\nA=second\n")))
    }

    @Test
    fun `an empty value is kept as an empty string`() {
        assertEquals(mapOf("A" to ""), readEnvFile(envFile("A=\n")))
    }

    @Test
    fun `an environment variable wins over the same name in the file and file-only names are kept`() {
        val settings = settingsFrom(envFile("A=file\nB=file\n"), mapOf("A" to "terminal", "C" to "terminal"))
        assertEquals(mapOf("A" to "terminal", "B" to "file", "C" to "terminal"), settings)
    }

    @Test
    fun `an environment variable that is set but empty does not hide the value in the file`() {
        val settings = settingsFrom(envFile("A=file\n"), mapOf("A" to "", "B" to "  "))
        assertEquals(mapOf("A" to "file"), settings)
    }
}
