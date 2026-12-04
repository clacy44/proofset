package io.github.clacy44.creative.hero

import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Product
import io.github.clacy44.creative.storage.LocalStorage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

private class CountingGenerator(private val bytes: ByteArray, override val isPlaceholder: Boolean = false) : ImageGenerator {
    override val id = "fake"
    val requests = mutableListOf<Pair<String, AspectRatio>>()

    override suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray {
        requests += prompt to ratio
        return bytes
    }
}

class HeroResolverTest {
    @TempDir
    lateinit var dir: Path

    private val product = Product("citrus", "Citrus Water", "Sparkling water")
    private val png = encode("png")
    private val jpg = encode("jpg")

    private fun encode(format: String): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), format, out)
        return out.toByteArray()
    }

    private fun assets() = LocalStorage(dir)

    private fun resolve(
        generator: ImageGenerator,
        prompt: String = "a prompt",
        shape: AspectRatio = AspectRatio.SQUARE,
    ) = runBlocking { resolveHero(product, shape, prompt, assets(), generator) }

    private fun generatedFiles() = Files.walk(dir).use { files ->
        files.filter { it.fileName.toString().startsWith("generated-") }.toList()
    }

    @Test
    fun `generationShape is square for every ratio in single mode`() =
        AspectRatio.entries.forEach { assertEquals(AspectRatio.SQUARE, generationShape(it, HeroMode.SINGLE)) }

    @Test
    fun `generationShape is the ratio itself in per-ratio mode`() =
        AspectRatio.entries.forEach { assertEquals(it, generationShape(it, HeroMode.PER_RATIO)) }

    @Test
    fun `a supplied hero png is returned as supplied and the generator is not called`() {
        assets().write("citrus/hero.png", png)
        val generator = CountingGenerator(png)
        assertEquals(HeroSource.SUPPLIED, resolve(generator).source)
        assertEquals(0, generator.requests.size)
    }

    @Test
    fun `a supplied hero wins over an image generated earlier`() {
        assets().write("citrus/hero.png", png)
        assets().write("citrus/generated-1x1-a98310ef.png", png)
        assertEquals(HeroSource.SUPPLIED, resolve(CountingGenerator(png)).source)
    }

    @Test
    fun `a supplied hero jpg is found too`() {
        assets().write("citrus/hero.jpg", jpg)
        assertEquals(HeroSource.SUPPLIED, resolve(CountingGenerator(png)).source)
    }

    @Test
    fun `with no asset the generator is called once and the image is saved under the expected key`() {
        val generator = CountingGenerator(png)
        val hero = resolve(generator)
        assertEquals(HeroSource.GENERATED_NOW, hero.source)
        assertEquals(1, generator.requests.size)
        assertEquals(listOf("a prompt" to AspectRatio.SQUARE), generator.requests)
        assertTrue(assets().exists("citrus/generated-1x1-a98310ef.png"))
    }

    @Test
    fun `a second resolve with the same prompt does not call the generator and is generated earlier`() {
        val generator = CountingGenerator(png)
        resolve(generator)
        assertEquals(HeroSource.GENERATED_EARLIER, resolve(generator).source)
        assertEquals(1, generator.requests.size)
    }

    @Test
    fun `a changed prompt generates again`() {
        val generator = CountingGenerator(png)
        resolve(generator, prompt = "one")
        assertEquals(HeroSource.GENERATED_NOW, resolve(generator, prompt = "two").source)
        assertEquals(2, generator.requests.size)
    }

    @Test
    fun `a different shape generates again`() {
        val generator = CountingGenerator(png)
        resolve(generator, shape = AspectRatio.SQUARE)
        assertEquals(HeroSource.GENERATED_NOW, resolve(generator, shape = AspectRatio.PORTRAIT).source)
        assertEquals(2, generator.requests.size)
        assertEquals(AspectRatio.PORTRAIT, generator.requests.last().second)
    }

    @Test
    fun `single mode generates once for every ratio`() {
        val generator = CountingGenerator(png)
        AspectRatio.entries.forEach { resolve(generator, shape = generationShape(it, HeroMode.SINGLE)) }
        assertEquals(1, generator.requests.size)
    }

    @Test
    fun `per-ratio mode generates once for each ratio`() {
        val generator = CountingGenerator(png)
        AspectRatio.entries.forEach { resolve(generator, shape = generationShape(it, HeroMode.PER_RATIO)) }
        assertEquals(AspectRatio.entries.size, generator.requests.size)
    }

    @Test
    fun `a placeholder generator gives a placeholder and writes nothing`() {
        assertEquals(HeroSource.PLACEHOLDER, resolve(CountingGenerator(png, isPlaceholder = true)).source)
        assertFalse(Files.exists(dir.resolve("citrus")))
    }

    @Test
    fun `jpeg bytes from the generator are saved as jpg and found again`() {
        val generator = CountingGenerator(jpg)
        resolve(generator)
        assertTrue(generatedFiles().single().fileName.toString().endsWith(".jpg"))
        assertEquals(HeroSource.GENERATED_EARLIER, resolve(generator).source)
        assertEquals(1, generator.requests.size)
    }

    @Test
    fun `bytes that are not an image raise an error naming the generator they came from`() {
        val error = assertFailsWith<IllegalStateException> { resolve(CountingGenerator(byteArrayOf(1, 2, 3))) }
        assertEquals("the image from generator fake is not a readable image", error.message)
    }

    @Test
    fun `bytes that are not an image are not saved`() {
        assertFailsWith<IllegalStateException> { resolve(CountingGenerator(byteArrayOf(1, 2, 3))) }
        assertTrue(generatedFiles().isEmpty())
    }

    @Test
    fun `a truncated png raises an error naming the generator it came from`() {
        val error = assertFailsWith<IllegalStateException> { resolve(CountingGenerator(png.copyOf(20))) }
        assertEquals("the image from generator fake is not a readable image", error.message)
    }
}
