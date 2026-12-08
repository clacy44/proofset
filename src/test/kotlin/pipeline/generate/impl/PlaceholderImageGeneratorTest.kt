package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.model.AspectRatio
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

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
    fun `different prompts give different bytes`() =
        assertFalse(generate("a prompt").contentEquals(generate("another prompt")))

    @Test
    fun `it is marked as a placeholder`() = assertTrue(generator.isPlaceholder)

    @Test
    fun `it cannot use a reference photo`() = assertFalse(generator.usesReference)

    @Test
    fun `its id is placeholder`() = assertEquals("placeholder", generator.id)
}
