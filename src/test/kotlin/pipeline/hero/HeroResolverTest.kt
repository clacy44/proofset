package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

private class CountingGenerator(
    private val bytes: ByteArray,
    override val isPlaceholder: Boolean = false
) : ImageGenerator {

    override val id = "fake"
    val requests = mutableListOf<Pair<String, AspectRatio>>()
    val references = mutableListOf<ReferenceImage?>()

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        requests += prompt to ratio
        references += reference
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
        withReference: Boolean = false
    ) = runBlocking { resolveHero(product, shape, prompt, assets(), generator, withReference) }

    private val photo = byteArrayOf(7, 8, 9)

    private fun putPhoto(bytes: ByteArray = photo, name: String = "reference.png") = assets().write("citrus/$name", bytes)

    private fun expectedName(prompt: String, photoBytes: ByteArray?): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(prompt.toByteArray(Charsets.UTF_8))

        if (photoBytes != null)
            digest.update(photoBytes)

        return "generated-1x1-${HexFormat.of().formatHex(digest.digest()).take(8)}.png"
    }

    private fun handedReference(name: String, bytes: ByteArray): ReferenceImage {
        putPhoto(bytes, name)
        val generator = CountingGenerator(png)
        resolve(generator, withReference = true)
        return assertNotNull(generator.references.single())
    }

    private fun generatedName() = generatedFiles().single().fileName.toString()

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

    @Test
    fun `the generator is handed reference png with the png MIME type`() {
        val reference = handedReference("reference.png", byteArrayOf(1, 2))
        assertEquals("image/png", reference.mimeType)
        assertContentEquals(byteArrayOf(1, 2), reference.bytes)
    }

    @Test
    fun `the generator is handed reference jpg with the jpeg MIME type`() {
        assertEquals("image/jpeg", handedReference("reference.jpg", byteArrayOf(3)).mimeType)
    }

    @Test
    fun `the generator is handed reference jpeg with the jpeg MIME type`() {
        val reference = handedReference("reference.jpeg", byteArrayOf(4))
        assertEquals("image/jpeg", reference.mimeType)
        assertContentEquals(byteArrayOf(4), reference.bytes)
    }

    @Test
    fun `png is preferred when several reference files exist`() {
        putPhoto(byteArrayOf(3), "reference.jpg")
        val reference = handedReference("reference.png", byteArrayOf(1))
        assertEquals("image/png", reference.mimeType)
        assertContentEquals(byteArrayOf(1), reference.bytes)
    }

    @Test
    fun `withReference with no photo gives no reference, and another product's photo is ignored`() {
        assets().write("other/reference.png", byteArrayOf(1))
        val generator = CountingGenerator(png)
        val hero = resolve(generator, withReference = true)
        assertNull(generator.references.single())
        assertFalse(hero.fromReference)
        assertEquals("generated-1x1-a98310ef.png", generatedName())
    }

    @Test
    fun `a supplied hero is returned without the reference photo being read`() {
        assets().write("citrus/hero.png", png)
        val storage = object : Storage by assets() {
            override fun read(key: String): ByteArray =
                if (key.contains("reference")) error("read of $key") else assets().read(key)
        }
        storage.write("citrus/reference.png", photo)
        val hero = runBlocking { resolveHero(product, AspectRatio.SQUARE, "a prompt", storage, CountingGenerator(png), true) }
        assertEquals(HeroSource.SUPPLIED, hero.source)
    }

    @Test
    fun `hasReference is true only when one of the three files exists`() {
        assertFalse(hasReference(product, assets()))
        assets().write("citrus/reference.jpeg", byteArrayOf(1))
        assertTrue(hasReference(product, assets()))
    }

    @Test
    fun `hasReference does not read the photo`() {
        val storage = object : Storage by assets() {
            override fun read(key: String): ByteArray = error("read of $key")
        }
        storage.write("citrus/reference.png", byteArrayOf(1))
        assertTrue(hasReference(product, storage))
    }

    @Test
    fun `a reference changes the name of the generated file`() {
        putPhoto()
        resolve(CountingGenerator(png), withReference = true)
        assertNotEquals("generated-1x1-a98310ef.png", generatedName())
        assertEquals(expectedName("a prompt", photo), generatedName())
    }

    @Test
    fun `with no reference the generated file has the name earlier runs gave it`() {
        resolve(CountingGenerator(png))
        assertEquals("generated-1x1-a98310ef.png", generatedName())
    }

    @Test
    fun `the generator is handed the reference`() {
        val generator = CountingGenerator(png)
        putPhoto()
        resolve(generator, withReference = true)
        val handed = assertNotNull(generator.references.single())
        assertContentEquals(photo, handed.bytes)
        assertEquals("image/png", handed.mimeType)
    }

    @Test
    fun `the generator is handed no reference when there is none`() {
        val generator = CountingGenerator(png)
        resolve(generator)
        assertNull(generator.references.single())
    }

    @Test
    fun `the same prompt and the same reference bytes find the earlier image without calling the generator`() {
        val generator = CountingGenerator(png)
        putPhoto()
        resolve(generator, withReference = true)
        putPhoto(byteArrayOf(7, 8, 9))
        val again = resolve(generator, withReference = true)
        assertEquals(HeroSource.GENERATED_EARLIER, again.source)
        assertEquals(1, generator.requests.size)
    }

    @Test
    fun `different reference bytes call the generator again`() {
        val generator = CountingGenerator(png)
        putPhoto()
        resolve(generator, withReference = true)
        putPhoto(byteArrayOf(7, 8, 10))
        val other = resolve(generator, withReference = true)
        assertEquals(HeroSource.GENERATED_NOW, other.source)
        assertEquals(2, generator.requests.size)
        assertEquals(2, generatedFiles().size)
    }

    @Test
    fun `an image made without a reference is not found when a reference is given`() {
        val generator = CountingGenerator(png)
        resolve(generator)
        putPhoto()
        assertEquals(HeroSource.GENERATED_NOW, resolve(generator, withReference = true).source)
        assertEquals(2, generator.requests.size)
    }

    @Test
    fun `fromReference is true for an image generated now with a reference`() {
        putPhoto()
        val hero = resolve(CountingGenerator(png), withReference = true)
        assertEquals(HeroSource.GENERATED_NOW, hero.source)
        assertTrue(hero.fromReference)
    }

    @Test
    fun `fromReference is true for an image generated earlier with a reference`() {
        val generator = CountingGenerator(png)
        putPhoto()
        resolve(generator, withReference = true)
        val hero = resolve(generator, withReference = true)
        assertEquals(HeroSource.GENERATED_EARLIER, hero.source)
        assertTrue(hero.fromReference)
    }

    @Test
    fun `fromReference is false without a reference`() {
        val generator = CountingGenerator(png)
        assertFalse(resolve(generator).fromReference)
        assertFalse(resolve(generator).fromReference)
    }

    @Test
    fun `fromReference is false for a supplied hero even when a reference is given, and the generator is not called`() {
        assets().write("citrus/hero.png", png)
        val generator = CountingGenerator(png)
        putPhoto()
        val hero = resolve(generator, withReference = true)
        assertEquals(HeroSource.SUPPLIED, hero.source)
        assertFalse(hero.fromReference)
        assertEquals(0, generator.requests.size)
    }

    @Test
    fun `a supplied hero's key is the asset it was read from`() {
        assets().write("citrus/hero.jpg", jpg)
        assertEquals("citrus/hero.jpg", resolve(CountingGenerator(png)).key)
    }

    @Test
    fun `a hero generated now has the key it was written to, and the same image found later has the same key`() {
        val now = resolve(CountingGenerator(png))
        assertEquals(HeroSource.GENERATED_NOW, now.source)
        assertEquals("citrus/" + generatedName(), now.key)
        val later = resolve(CountingGenerator(png))
        assertEquals(HeroSource.GENERATED_EARLIER, later.source)
        assertEquals(now.key, later.key)
    }

    @Test
    fun `a placeholder has no key`() {
        assertNull(resolve(CountingGenerator(png, isPlaceholder = true)).key)
    }

    @Test
    fun `hero sources are written in lower camel case`() {
        val json = Json
        assertEquals(
            listOf("supplied", "generatedEarlier", "generatedNow", "placeholder"),
            HeroSource.entries.map { json.encodeToString(HeroSource.serializer(), it).trim('"') }
        )
    }

    private val logo = ReferenceImage(byteArrayOf(4, 5, 6), "image/png")

    @Test
    fun `a logo is handed to the generator when the product has no photo, and names the image by the prompt and the logo's bytes`() {
        val generator = CountingGenerator(png)
        val first = runBlocking { resolveHero(product, AspectRatio.SQUARE, "a logo prompt", assets(), generator, false, logo) }
        assertSame(logo, generator.references.single())
        assertEquals(HeroSource.GENERATED_NOW, first.source)
        assertFalse(first.fromReference, "no photograph of the product was used")
        assertEquals(expectedName("a logo prompt", logo.bytes), generatedName())
        val again = runBlocking { resolveHero(product, AspectRatio.SQUARE, "a logo prompt", assets(), generator, false, logo) }
        assertEquals(HeroSource.GENERATED_EARLIER, again.source)
        assertEquals(1, generator.requests.size)
    }

    @Test
    fun `a different logo gives a different name, so the image is generated again`() {
        val generator = CountingGenerator(png)
        runBlocking { resolveHero(product, AspectRatio.SQUARE, "a logo prompt", assets(), generator, false, logo) }
        runBlocking { resolveHero(product, AspectRatio.SQUARE, "a logo prompt", assets(), generator, false, ReferenceImage(byteArrayOf(9), "image/png")) }
        assertEquals(2, generator.requests.size)
        assertEquals(2, generatedFiles().size)
    }

    @Test
    fun `the product's photo is handed over instead of a logo`() {
        putPhoto()
        val generator = CountingGenerator(png)
        val hero = runBlocking { resolveHero(product, AspectRatio.SQUARE, "a prompt", assets(), generator, true, logo) }
        assertContentEquals(photo, generator.references.single()!!.bytes)
        assertTrue(hero.fromReference)
        assertEquals(expectedName("a prompt", photo), generatedName())
    }

    @Test
    fun `a supplied hero is returned as it is when a logo is given`() {
        assets().write("citrus/hero.png", png)
        val generator = CountingGenerator(png)
        assertEquals(HeroSource.SUPPLIED, runBlocking { resolveHero(product, AspectRatio.SQUARE, "a prompt", assets(), generator, false, logo) }.source)
        assertTrue(generator.requests.isEmpty())
    }
}
