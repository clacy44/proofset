package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import io.github.clacy44.creative.pipeline.utils.settingsFrom
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

class KeyStoreTest {
    @TempDir
    lateinit var dir: Path

    private val gemini = ProviderKey.GEMINI.setting
    private val file: Path get() = dir.resolve("settings").resolve(".env")

    private fun store(
        text: String? = null,
        environment: Map<String, String> = emptyMap(),
        move: ((Path, Path) -> Unit)? = null
    ): KeyStore {
        if (text != null) settingsFileWith(file, text)
        return KeyStore(if (move == null) KeyFile(file) else KeyFile(file, move), environment, null)
    }

    private fun refusal(block: suspend () -> Unit): ApiException = assertFailsWith<ApiException> { runBlocking { block() } }

    @Test
    fun `a variable that is set wins over the file and makes the provider read-only, and a blank one does not hide the file`() {
        val withVariable = store("$gemini=$KEY_ONE\n", mapOf(gemini to KEY_TWO))
        assertEquals(KEY_TWO, withVariable.current()[gemini])
        assertEquals(KeySource.ENVIRONMENT, withVariable.source(ProviderKey.GEMINI))
        assertTrue(withVariable.view(ProviderKey.GEMINI).fileAlsoHolds)
        assertFalse(withVariable.view(ProviderKey.GEMINI).editable)
        val before = Files.readAllBytes(file)
        assertEquals("key_from_environment", refusal { withVariable.save(ProviderKey.GEMINI, KEY_ONE + "-x") }.code)
        assertEquals("key_from_environment", refusal { withVariable.remove(ProviderKey.GEMINI) }.code)
        assertContentEquals(before, Files.readAllBytes(file), "neither the save nor the removal touched the file")
        assertEquals(KEY_TWO, withVariable.current()[gemini])

        val withBlank = store("$gemini=$KEY_ONE\n", mapOf(gemini to "  "))
        assertEquals(KEY_ONE, withBlank.current()[gemini])
        assertEquals(KeySource.FILE, withBlank.source(ProviderKey.GEMINI))
        assertTrue(withBlank.view(ProviderKey.GEMINI).editable)
    }

    @Test
    fun `a save and a removal change what is current and count a version, and a snapshot taken before is unchanged after`() = runBlocking {
        val store = store()
        assertEquals(KeySource.NONE, store.source(ProviderKey.GEMINI))
        val before = store.current()
        val saved = store.save(ProviderKey.GEMINI, KEY_ONE)
        assertEquals(KEY_ONE, store.current()[gemini])
        assertNull(before[gemini], "the map taken before the save is not changed by it")
        assertEquals(1, saved.version)
        assertTrue(saved.configured && saved.usable && saved.editable)
        assertEquals(KeySource.FILE, saved.source)
        assertEquals(2, store.save(ProviderKey.GEMINI, KEY_TWO).version)
        assertEquals(KEY_TWO, store.current()[gemini])
        val removed = store.remove(ProviderKey.GEMINI)
        assertFalse(removed.configured)
        assertEquals(3, removed.version)
        assertNull(store.current()[gemini])
        assertEquals(
            3,
            store.remove(ProviderKey.GEMINI).version,
            "removing what is not there changes nothing and counts nothing"
        )
        assertEquals(0, store.version(ProviderKey.OPENAI))
    }

    @Test
    fun `a replaced or removed key stays in what is held, and the keys of the start are held from the start`() = runBlocking {
        val store = store("$gemini=$KEY_ONE\n")
        assertEquals(listOf(KEY_ONE), store.held())
        store.save(ProviderKey.GEMINI, KEY_TWO)
        assertEquals(setOf(KEY_ONE, KEY_TWO), store.held().toSet())
        store.remove(ProviderKey.GEMINI)
        assertEquals(setOf(KEY_ONE, KEY_TWO), store.held().toSet(), "a removal does not shrink it")
    }

    @Test
    fun `two saves at the same moment leave one line in the file and a current key that equals it`() = runBlocking {
        val store = store("A=1\n")
        val keys = (1..12).map { "test-key-number-$it-test-key-number" }
        keys.map { key -> async(Dispatchers.Default) { store.save(ProviderKey.GEMINI, key) } }.awaitAll()
        val lines = withContext(Dispatchers.IO) { Files.readAllLines(file) }.filter { it.startsWith(gemini) }
        assertEquals(1, lines.size)
        assertEquals(store.current()[gemini], lines.single().substringAfter("="))
        assertEquals(keys.toSet(), store.held().toSet())
        assertEquals(12, store.version(ProviderKey.GEMINI))
    }

    @Test
    fun `a value that cannot be a key is refused with a sentence that holds no piece of it, and is neither held nor written`() {
        val store = store("A=1\n")
        val before = Files.readAllBytes(file)
        val refused = listOf(
            "",
            "   ",
            "$KEY_ONE with a space",
            "$KEY_ONE\"quoted",
            "$KEY_ONE'quoted",
            "\u201c$KEY_ONE\u201d",
            "$KEY_ONE\nnext",
            "$KEY_ONE\u200b",
            "a".repeat(MIN_KEY_LENGTH - 1),
            "b".repeat(MAX_KEY_LENGTH + 1)
        )
        for (value in refused) {
            val e = refusal { store.save(ProviderKey.GEMINI, value) }
            assertEquals(HttpStatusCode.BadRequest, e.status)
            assertEquals("bad_request", e.code)
            for (piece in piecesOf(value)) assertFalse(
                e.message.orEmpty().contains(piece),
                "the sentence quotes part of the value"
            )
        }
        assertEquals(emptyList<String>(), store.held())
        assertContentEquals(before, Files.readAllBytes(file))
        assertNull(store.current()[gemini])
        assertEquals(
            "A key is $MIN_KEY_LENGTH to $MAX_KEY_LENGTH characters long, but this one has 19.",
            refusal { store.save(ProviderKey.GEMINI, "a".repeat(19)) }.message
        )
    }

    @Test
    fun `a key the file holds is read by a second store and by the start path, and the removal is read the same way`() = runBlocking {
        val first = store("S3_BUCKET=b\n")
        first.save(ProviderKey.OPENAI, KEY_ONE)
        assertEquals(KEY_ONE, KeyStore(KeyFile(file), emptyMap(), null).current()[ProviderKey.OPENAI.setting])
        assertEquals(KEY_ONE, settingsFrom(file, emptyMap())[ProviderKey.OPENAI.setting])
        assertEquals("b", settingsFrom(file, emptyMap())["S3_BUCKET"])
        first.remove(ProviderKey.OPENAI)
        assertNull(KeyStore(KeyFile(file), emptyMap(), null).current()[ProviderKey.OPENAI.setting])
    }

    @Test
    fun `the view of a key has no field that holds a part of it`() = runBlocking {
        val store = store()
        val text = studioJson.encodeToString(store.save(ProviderKey.GEMINI, KEY_ONE))
        assertNoPiece(text, "the view", KEY_ONE)
        assertTrue(text.contains("\"provider\":\"gemini\"") && text.contains("\"source\":\"file\""))
    }

    @Test
    fun `a store with no settings file cannot change a key`() {
        val fixed = KeyStore(null, mapOf(gemini to KEY_ONE), null)
        assertEquals(KEY_ONE, fixed.current()[gemini])
        assertEquals("keys_fixed", refusal { fixed.save(ProviderKey.OPENAI, KEY_TWO) }.code)
        assertEquals("keys_fixed", refusal { fixed.remove(ProviderKey.GEMINI) }.code)
        assertFalse(fixed.view(ProviderKey.OPENAI).editable)
    }

    @Test
    fun `a write that fails leaves the file and the current key as they were, holds the value, and says so without it`() {
        val store = store("A=1\n", move = { _, _ -> throw IOException("could not move $KEY_TWO") })
        val before = Files.readAllBytes(file)
        val e = refusal { store.save(ProviderKey.GEMINI, KEY_TWO) }
        assertEquals(HttpStatusCode.InternalServerError, e.status)
        assertEquals("settings_not_saved", e.code)
        assertEquals(
            "The key could not be saved: Proofset's settings file could not be written. Nothing was changed.",
            e.message
        )
        assertContentEquals(before, Files.readAllBytes(file))
        assertNull(store.current()[gemini])
        assertEquals(0, store.version(ProviderKey.GEMINI))
        assertTrue(KEY_TWO in store.held(), "the value is held from the moment it is checked, so that it is cleaned from every message")
        assertEquals(emptyList(), Files.list(file.parent).use { s -> s.map { it.fileName.toString() }.toList().filter { it.endsWith(".tmp") } })
    }

    /**
     * Runs [change] on a store over [text]; the caller is cancelled after the file was replaced and before the change
     * returned. The store is returned once the change has ended.
     */
    private fun cancelledAfterReplace(text: String, change: suspend (KeyStore) -> Unit): KeyStore {
        val replaced = CountDownLatch(1)
        val release = CountDownLatch(1)
        val store = store(text, move = { from, to ->
            replaceFile(from, to)
            replaced.countDown()
            release.await(10, TimeUnit.SECONDS)
        })
        runBlocking {
            val job = launch(Dispatchers.Default) { change(store) }
            assertTrue(withContext(Dispatchers.IO) { replaced.await(10, TimeUnit.SECONDS) }, "the file was replaced")
            job.cancel()
            release.countDown()
            job.join()
        }
        return store
    }

    @Test
    fun `a save whose caller is cancelled after the file was replaced leaves the current key equal to the file and counts the change`() {
        val store = cancelledAfterReplace("$gemini=$KEY_ONE\n") { it.save(ProviderKey.GEMINI, KEY_TWO) }
        assertEquals(KEY_TWO, readEnvFile(file)[gemini])
        assertEquals(readEnvFile(file)[gemini], store.current()[gemini])
        assertEquals(1, store.version(ProviderKey.GEMINI))
    }

    @Test
    fun `a removal whose caller is cancelled after the file was replaced leaves the current key equal to the file and counts the change`() {
        val store = cancelledAfterReplace("$gemini=$KEY_ONE\n") { it.remove(ProviderKey.GEMINI) }
        assertNull(readEnvFile(file)[gemini])
        assertEquals(readEnvFile(file)[gemini], store.current()[gemini])
        assertEquals(1, store.version(ProviderKey.GEMINI))
    }

    @Test
    fun `a settings file that is not plain text is refused with its own sentence and is not written`() {
        val store = store("A=1\n")
        val bytes = byteArrayOf(0x41, 0x3d, 0xc3.toByte(), 0x28, 0x0a)
        Files.write(file, bytes)
        val e = refusal { store.save(ProviderKey.GEMINI, KEY_ONE) }
        assertEquals("settings_file_unreadable", e.code)
        assertContentEquals(bytes, Files.readAllBytes(file))
    }
}
