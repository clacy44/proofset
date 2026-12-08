package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.events.HeroStarted
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/** A generator that keeps the prompt and the reference of every call, and answers with a small picture. */
private class SpyGenerator(override val usesReference: Boolean) : ImageGenerator {
    override val id = "spy"
    val prompts = CopyOnWriteArrayList<String>()
    val references = CopyOnWriteArrayList<ReferenceImage?>()
    private val picture = ByteArrayOutputStream()
        .also { ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", it) }
        .toByteArray()

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        prompts += prompt
        references += reference
        return picture
    }
}

class HeroStageTest {
    @TempDir
    lateinit var dir: Path

    private val product = Product("citrus", "Citrus Water", "Sparkling water")
    private val brief = Brief(
        "summer",
        Market("Mexico", "es-MX"),
        "Active adults",
        "Refresh",
        products = listOf(product)
    )
    private val brand = Brand(
        "Larkwell",
        "logo.png",
        "font.ttf",
        "#FFFFFF",
        "#FF7A1A",
        imageStyle = "bright natural light"
    )
    private val logo = ReferenceImage(byteArrayOf(4, 5, 6), "image/png")
    private val photo = byteArrayOf(7, 8, 9)

    private fun resolve(
        generator: ImageGenerator,
        logo: ReferenceImage?,
        withPhoto: Boolean = false,
        events: (PipelineEvent) -> Unit = {}
    ): HeroResults {
        val assets = LocalStorage(dir)
        if (withPhoto) assets.write("citrus/reference.png", photo)
        return runBlocking { resolveHeroes(brief, brand, HeroMode.SINGLE, assets, generator, events, logo = logo) }
    }

    private fun expected(reference: PromptReference) = heroPrompt(product, brief, brand, AspectRatio.SQUARE, reference)

    @Test
    fun `a product with no photo is generated from the logo and the logo prompt when the generator takes a reference`() {
        val generator = SpyGenerator(usesReference = true)
        val started = CopyOnWriteArrayList<HeroStarted>()
        val results = resolve(generator, logo) { if (it is HeroStarted) started += it }
        assertEquals(listOf(expected(PromptReference.LOGO)), generator.prompts.toList())
        assertContentEquals(logo.bytes, generator.references.single()!!.bytes)
        assertEquals("image/png", generator.references.single()!!.mimeType)
        assertTrue(expected(PromptReference.LOGO).startsWith("The attached image is the brand's logo. "))
        assertEquals(
            listOf(expected(PromptReference.LOGO)),
            started.map { it.prompt },
            "the event carries the logo prompt"
        )
        assertTrue(started.single().withReference)
        val hero = results.heroes.getValue("citrus" to AspectRatio.SQUARE)
        assertEquals(HeroSource.GENERATED_NOW, hero.source)
        assertFalse(hero.fromReference, "no photograph of the product was used")
        assertTrue(results.failures.isEmpty() && results.warnings.isEmpty())
    }

    @Test
    fun `a product with its own photo keeps the photo and today's prompt, whatever logo there is`() {
        val generator = SpyGenerator(usesReference = true)
        val results = resolve(generator, logo, withPhoto = true)
        assertEquals(listOf(expected(PromptReference.PHOTO)), generator.prompts.toList())
        assertContentEquals(photo, generator.references.single()!!.bytes)
        assertEquals(
            heroPrompt(product, brief, brand, AspectRatio.SQUARE, withReference = true),
            generator.prompts.single()
        )
        assertTrue(results.heroes.getValue("citrus" to AspectRatio.SQUARE).fromReference)
    }

    @Test
    fun `a generator that takes no reference is given nothing and the no-reference prompt, with or without a photo`() {
        listOf(false, true).forEach { withPhoto ->
            val generator = SpyGenerator(usesReference = false)
            val results = resolve(generator, logo, withPhoto)
            assertEquals(
                listOf(heroPrompt(product, brief, brand, AspectRatio.SQUARE)),
                generator.prompts.toList(),
                "photo: $withPhoto"
            )
            assertNull(generator.references.single())
            assertEquals(withPhoto, results.warnings.isNotEmpty(), "the photo that could not be used is still reported")
            Files.walk(dir).use { files -> files.filter { Files.isRegularFile(it) }.forEach { Files.delete(it) } }
        }
    }

    @Test
    fun `with no logo the prompt and the call are those of a product with no photo`() {
        val generator = SpyGenerator(usesReference = true)
        resolve(generator, null)
        assertEquals(listOf(heroPrompt(product, brief, brand, AspectRatio.SQUARE)), generator.prompts.toList())
        assertNull(generator.references.single())
    }

    @Test
    fun `the logo of a brand kit is encoded as a PNG that keeps its pixels and its transparency`() {
        val picture = BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB)
        picture.setRGB(0, 0, Color(10, 20, 30, 255).rgb)
        picture.setRGB(1, 0, Color(200, 100, 50, 0).rgb)
        val reference = assertNotNull(logoReference(picture))
        assertEquals("image/png", reference.mimeType)
        val back = ImageIO.read(ByteArrayInputStream(reference.bytes))
        assertEquals(3, back.width); assertEquals(2, back.height)
        assertEquals(picture.getRGB(0, 0), back.getRGB(0, 0))
        assertEquals(0, back.getRGB(1, 0) ushr 24, "the transparent pixel stays transparent")
    }
}
