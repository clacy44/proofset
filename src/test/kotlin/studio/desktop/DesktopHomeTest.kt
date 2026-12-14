package io.github.clacy44.creative.studio.desktop

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class DesktopHomeTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `both spellings of --data name the folder, and no argument leaves it open`() {
        assertEquals(Path.of("one"), parseDesktopArgs(arrayOf("--data", "one")).data)
        assertEquals(Path.of("two"), parseDesktopArgs(arrayOf("--data=two")).data)
        assertNull(parseDesktopArgs(emptyArray()).data)
    }

    @Test
    fun `a folder name that is not a valid path is a usage mistake`() {
        assertFailsWith<DesktopUsageException> { parseDesktopArgs(arrayOf("--data", "a\u0000b")) }
        assertFailsWith<DesktopUsageException> { parseDesktopArgs(arrayOf("--data=a\u0000b")) }
    }

    @Test
    fun `an unknown flag, a stray word and a missing value are usage mistakes`() {
        listOf(
            arrayOf("--bogus"),
            arrayOf("--bogus=1"),
            arrayOf("stray"),
            arrayOf("--data"),
            arrayOf("--data="),
            arrayOf("--data", " "),
            arrayOf("--data", "x", "--port", "1")
        ).forEach { args ->
            assertFailsWith<DesktopUsageException>(args.joinToString(" ")) { parseDesktopArgs(args) }
        }
    }

    @Test
    fun `the data folder is Proofset under LOCALAPPDATA unless --data says otherwise`() {
        val environment = mapOf("LOCALAPPDATA" to dir.resolve("local").toString())
        assertEquals(dir.resolve("local").resolve("Proofset"), dataFolderFor(DesktopArgs(null), environment))
        assertEquals(dir.resolve("chosen"), dataFolderFor(DesktopArgs(dir.resolve("chosen")), environment))
        assertEquals(dir.resolve("chosen"), dataFolderFor(DesktopArgs(dir.resolve("chosen")), emptyMap()))
    }

    @Test
    fun `a missing or blank LOCALAPPDATA with no --data is an error that names the way out`() {
        listOf(emptyMap(), mapOf("LOCALAPPDATA" to ""), mapOf("LOCALAPPDATA" to "  ")).forEach { environment ->
            val e = assertFailsWith<DesktopHomeException> { dataFolderFor(DesktopArgs(null), environment) }
            assertTrue("--data" in e.message.orEmpty(), e.message)
        }
    }

    @Test
    fun `everything the program writes is under the data folder`() {
        val home = DesktopHome(dir.resolve("data"))
        home.create()
        listOf(
            home.workspace,
            home.envFile,
            home.logs,
            home.logFile,
            home.previousLogFile,
            home.webView2,
            home.lockFile
        ).forEach {
            assertTrue(it.startsWith(home.data), "$it is not under ${home.data}")
        }
        assertTrue(Files.isDirectory(home.logs))
        assertTrue(Files.isDirectory(home.webView2))
        assertEquals("studio.log", home.logFile.fileName.toString())
        assertEquals("studio.previous.log", home.previousLogFile.fileName.toString())
        assertEquals("proofset.lock", home.lockFile.fileName.toString())
    }

    @Test
    fun `the lock is held until it is released`() {
        val file = dir.resolve("proofset.lock")
        val first = assertNotNull(takeInstanceLock(file))
        assertNull(takeInstanceLock(file), "a second holder must not get it")
        first.close()
        val again = assertNotNull(takeInstanceLock(file), "released, the lock can be taken again")
        again.close()
    }

    @Test
    fun `the app folder is the folder of the jar, or the classes folder itself`() {
        val jar = Files.createFile(dir.resolve("proofset.jar"))
        assertEquals(dir.toAbsolutePath(), appFolderOf(jar))
        val classes = Files.createDirectory(dir.resolve("classes"))
        assertEquals(classes, appFolderOf(classes))
    }

    @Test
    fun `the log of the last run is kept and the console goes to a new log`() {
        val home = DesktopHome(dir.resolve("data"))
        home.create()
        Files.writeString(home.logFile, "last run\n")
        val out = System.out
        val err = System.err
        val log = redirectConsoleToLog(home)

        try {
            println("a line with a non-ASCII letter: \u00e9")
            System.err.println("an error line")
        } finally {
            System.setOut(out)
            System.setErr(err)
            log.close()
        }

        assertEquals("last run\n", Files.readString(home.previousLogFile))
        val written = Files.readString(home.logFile)
        assertTrue("a line with a non-ASCII letter: \u00e9" in written, written)
        assertTrue("an error line" in written, written)
    }

    @Test
    fun `the first log line names the folder and says only whether each key is set`() {
        val home = DesktopHome(dir.resolve("data"))
        val line = startLine(home, mapOf("GEMINI_API_KEY" to "synthetic-key-value-1", "OPENAI_API_KEY" to " "))
        assertTrue(home.data.toString() in line, line)
        assertTrue("GEMINI_API_KEY set" in line, line)
        assertTrue("OPENAI_API_KEY not set" in line, line)
        assertTrue("PHOTOROOM_API_KEY not set" in line, line)
        assertFalse("synthetic-key-value-1" in line, line)
    }
}
