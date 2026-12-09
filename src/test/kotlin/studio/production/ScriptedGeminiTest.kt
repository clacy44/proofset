package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The scripted provider keeps what a test reads back (the text of each request and its pictures) without keeping the
 * same picture again for every request: a layout request carries the campaign's pictures with every call, and a test of
 * dozens of calls once held hundreds of megabytes of that text.
 */
class ScriptedGeminiTest {
    private val picture = ByteArray(40_000) { (it * 31 % 251).toByte() }
    private val data = Base64.getEncoder().encodeToString(picture)

    private fun request(text: String, mime: String = "image/png") =
        """{"model":"m","input":[{"type":"text","text":"$text"},{"type":"image","mime_type":"$mime","data":"$data"},{"type":"text","text":"after"}],"x":1}"""

    private fun scripted() = ScriptedGemini { _, _, _ -> HttpReply(200, "{}") }

    @Test
    fun `a request is read back as it was sent, and the pictures that came with it are the pictures it carried`() = runBlocking {
        val gemini = scripted()
        val first = request("one")
        val second = request("two")
        gemini.send(first)
        gemini.send(second)
        assertEquals(listOf(first, second), gemini.bodies.toList())
        assertEquals(listOf("one" + "after", "two" + "after"), gemini.inputs)
        assertEquals(2, gemini.pictures.size)

        for (sent in gemini.pictures) {
            val only = sent.single()
            assertEquals("image/png", only.mimeType)
            assertContentEquals(picture, only.bytes)
        }
    }

    @Test
    fun `a picture that many requests carry is kept once`() = runBlocking {
        val gemini = scripted()
        repeat(12) { gemini.send(request("call $it")) }
        assertEquals(12, gemini.bodies.size)
        assertTrue(gemini.bodies.all { data in it })
        val kept = gemini.pictures.map { it.single().bytes }
        kept.forEach { assertSame(kept.first(), it, "one decoded picture for every request that carries it") }
    }

    @Test
    fun `a request with no picture, and one that is not JSON, are kept as sent`() = runBlocking {
        val gemini = scripted()
        gemini.send("""{"input":"just words"}""")
        assertFailsWith<RuntimeException> { gemini.send("not json at all") }
        assertEquals(listOf("""{"input":"just words"}""", "not json at all"), gemini.bodies.toList())
        assertEquals(listOf(emptyList(), emptyList()), gemini.pictures.map { it.toList() })
    }
}
