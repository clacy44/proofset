package io.github.clacy44.creative.pipeline.generate.placeholder

import io.github.clacy44.creative.pipeline.model.AspectRatio
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

private const val PINNED_SQUARE_SHA256 = "3714c3dba9cd9d122f8f357793778f5da7379a28ea6e86faba44233a4572a894"

private fun sha256(bytes: ByteArray): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

class PlaceholderImageGeneratorTest {
    private val generator = PlaceholderImageGenerator()

    private fun generate(prompt: String, ratio: AspectRatio = AspectRatio.SQUARE) =
        runBlocking { generator.generate(prompt, ratio) }

    @Test
    fun `the image has exactly the size of every ratio`() {
        AspectRatio.entries.forEach { ratio ->
            val image = assertNotNull(ImageIO.read(ByteArrayInputStream(generate("a prompt", ratio))))
            assertEquals(ratio.width, image.width)
            assertEquals(ratio.height, image.height)
        }
    }

    @Test
    fun `the same prompt gives identical bytes`() =
        assertContentEquals(generate("a prompt"), generate("a prompt"))

    @Test
    fun `the bytes are the same on every dispatcher and are the ones the generator has always drawn`() {
        val prompt = "a red kettle on a wooden table"
        val expected = generate(prompt, AspectRatio.SQUARE)
        listOf(Dispatchers.Default, Dispatchers.IO, Dispatchers.Unconfined).forEach { dispatcher ->
            val drawn = runBlocking(dispatcher) { generator.generate(prompt, AspectRatio.SQUARE, null) }
            assertContentEquals(expected, drawn, "drawn on $dispatcher")
        }
        val nested = runBlocking { withContext(Dispatchers.IO) { generator.generate(prompt, AspectRatio.SQUARE) } }
        assertContentEquals(expected, nested)
        // Pinned from the generator before it moved onto Dispatchers.Default, so a change in drawing shows here.
        assertEquals(PINNED_SQUARE_SHA256, sha256(expected))
    }

    @Test
    fun `different prompts give different bytes`() =
        assertFalse(generate("a prompt").contentEquals(generate("another prompt")))

    @Test
    fun `it is marked as a placeholder`() = assertTrue(generator.isPlaceholder)

    @Test
    fun `it cannot use a reference photo`() = assertFalse(generator.usesReference)

    @Test
    fun `its id is placeholder`() = assertEquals("placeholder", generator.id)
}
