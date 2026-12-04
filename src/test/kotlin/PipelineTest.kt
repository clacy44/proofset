package io.github.clacy44.creative

import io.github.clacy44.creative.generate.ImageGenerationException
import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.generate.PlaceholderImageGenerator
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.hero.HeroSource
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.loadBrief
import io.github.clacy44.creative.report.RunReport
import io.github.clacy44.creative.storage.LocalStorage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

private val exampleBrief = loadBrief(Path.of("examples/brief.json"))
private const val CITRUS = "citrus-sparkling-water"
private const val CHOCOLATE = "sea-salt-dark-chocolate"

private fun png(size: Int): ByteArray {
    val bytes = ByteArrayOutputStream()
    ImageIO.write(BufferedImage(size, size, BufferedImage.TYPE_INT_RGB), "png", bytes)
    return bytes.toByteArray()
}

/** Counts its calls, so a test can see how often the pipeline paid for an image; it fails for any prompt containing [failFor]. */
private class FakeGenerator(private val failFor: String? = null) : ImageGenerator {
    override val id = "fake"
    val prompts = CopyOnWriteArrayList<String>() // the pipeline calls generate from several threads at once

    override suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray {
        prompts += prompt
        if (failFor != null && failFor in prompt) throw ImageGenerationException("the model refused")
        return png(2048)
    }
}

class PipelineTest {
    @TempDir
    lateinit var dir: Path

    private val assets get() = LocalStorage(dir.resolve("assets"))
    private val output get() = LocalStorage(dir.resolve("output"))

    private fun run(
        brief: Brief = exampleBrief,
        generator: ImageGenerator = PlaceholderImageGenerator(),
        mode: HeroMode = HeroMode.SINGLE,
    ): RunReport = runBlocking { runPipeline(brief, PipelineConfig(exampleBrandKit, assets, output, generator, mode, log = {})) }

    private fun outputFiles(): Set<String> = Files.walk(dir.resolve("output")).use { paths ->
        paths.filter(Files::isRegularFile).map { dir.resolve("output").relativize(it).joinToString("/") }.toList().toSet()
    }

    @Test
    fun `the example brief produces the twelve creatives and the two report files`() {
        run()
        val creatives = listOf(CITRUS, CHOCOLATE).flatMap { product ->
            AspectRatio.entries.flatMap { ratio ->
                listOf("en", "es-MX").map { "summer-refresh/$product/${ratio.folder}/$it.png" }
            }
        }
        assertEquals(creatives.toSet() + "summer-refresh/report.json" + "summer-refresh/report.html", outputFiles())
    }

    @Test
    fun `the report lists twelve creatives and the placeholder warning`() {
        val report = run()
        assertEquals(12, report.creatives.size)
        assertContains(report.warnings, "2 placeholder image(s) used: no image API key is set")
        assertTrue(report.warnings.none { "smaller than the output" in it })
    }

    @Test
    fun `the stage timings are not negative and add up to no more than the whole run`() {
        val report = run()
        assertTrue(report.heroMs >= 0)
        assertTrue(report.composeMs >= 0)
        assertTrue(report.heroMs + report.composeMs <= report.durationMs)
    }

    @Test
    fun `a prohibited word stops the run before anything is generated`() {
        val generator = FakeGenerator()
        val report = run(exampleBrief.copy(message = "Get it free"), generator)
        assertTrue(report.creatives.isEmpty())
        assertEquals(listOf("free"), report.legalFlags.map { it.word })
        assertTrue(generator.prompts.isEmpty())
        assertEquals(setOf("summer-refresh/report.json", "summer-refresh/report.html"), outputFiles())
    }

    @Test
    fun `single mode calls the generator once per product`() {
        val generator = FakeGenerator()
        run(generator = generator, mode = HeroMode.SINGLE)
        assertEquals(2, generator.prompts.size)
    }

    @Test
    fun `per-ratio mode calls the generator once per product and ratio`() {
        val generator = FakeGenerator()
        run(generator = generator, mode = HeroMode.PER_RATIO)
        assertEquals(6, generator.prompts.size)
    }

    @Test
    fun `a product with a supplied hero does not call the generator`() {
        assets.write("$CITRUS/hero.png", png(2048))
        val generator = FakeGenerator()
        val report = run(generator = generator)
        assertEquals(1, generator.prompts.size)
        assertContains(generator.prompts.single(), "Sea Salt Dark Chocolate")
        assertTrue(report.creatives.any { it.product == CITRUS && it.heroSource == HeroSource.SUPPLIED })
    }

    @Test
    fun `a second run generates nothing and reports the images as reused`() {
        val generator = FakeGenerator()
        assertEquals(2, run(generator = generator).imagesGenerated)
        val second = run(generator = generator)
        assertEquals(2, generator.prompts.size)
        assertEquals(0, second.imagesGenerated)
        assertEquals(2, second.imagesReused)
    }

    @Test
    fun `when the generator fails for one product the other product's creatives are still produced and the failure names it`() {
        val report = run(generator = FakeGenerator(failFor = "Sea Salt Dark Chocolate"))
        assertEquals(6, report.creatives.size)
        assertTrue(report.creatives.all { it.product == CITRUS })
        assertEquals(listOf("product $CHOCOLATE (1:1): the model refused"), report.failures)
    }

    @Test
    fun `a market without a translation produces English only and a warning`() {
        val report = run(exampleBrief.copy(translations = emptyMap()))
        assertEquals(6, report.creatives.size)
        assertTrue(report.creatives.all { it.locale == "en" })
        assertContains(report.warnings, "no translation for es-MX: English only")
    }

    @Test
    fun `a message too long to fit becomes failures, not an exception`() {
        val report = run(exampleBrief.copy(message = "refresh ".repeat(60)))
        assertEquals(6, report.failures.size)
        assertTrue(report.failures.all { it.startsWith("product ") && " en: " in it })
        assertTrue(report.creatives.all { it.locale == "es-MX" })
    }

    @Test
    fun `a supplied hero smaller than the output produces the low-resolution warning`() {
        assets.write("$CITRUS/hero.png", png(100))
        val report = run(generator = FakeGenerator())
        assertContains(report.warnings, "product $CITRUS 1:1: the hero image is smaller than the output and was scaled up")
        assertEquals(3, report.warnings.count { "smaller than the output" in it })
    }
}
