package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.events.Stage
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.pipeline.hero.logoReference
import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.pipeline.report.RunReport
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import io.github.clacy44.creative.pipeline.template.ContentSource
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.heroShapeFor
import io.github.clacy44.creative.pipeline.template.heroShapesNeeded
import io.github.clacy44.creative.pipeline.template.heroWindowAspect
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private val exampleBrief = loadBrief(Path.of("examples/larkwell/brief.json"))
private const val CITRUS = "citrus-sparkling-water"
private const val CHOCOLATE = "sea-salt-dark-chocolate"

/** Most cases make three formats, a square, a tall one and a strip, which keeps the suite quick. */
private val threeFormats = builtInFormats().filter { it.id in setOf("social-square", "story", "leaderboard") }

private fun png(size: Int): ByteArray {
    val bytes = ByteArrayOutputStream()
    ImageIO.write(BufferedImage(size, size, BufferedImage.TYPE_INT_RGB), "png", bytes)
    return bytes.toByteArray()
}

/** A picture with detail to lose: its left half is one color and its right half another, so it is not a flat fill. */
private fun detailedPng(size: Int): ByteArray {
    val picture = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)

    for (x in 0 until size)
        for (y in 0 until size)
            picture.setRGB(x, y, if (x < size / 2) 0x203040 else 0xE0D0C0)

    val bytes = ByteArrayOutputStream()
    ImageIO.write(picture, "png", bytes)

    return bytes.toByteArray()
}

/**
 * Counts its calls, so a test can see how often the pipeline paid for an image, and keeps each prompt with the
 * reference it came with; it fails for any prompt containing [failFor].
 */
private class FakeGenerator(
    private val failFor: String? = null,
    override val usesReference: Boolean = false
) : ImageGenerator {

    override val id = "fake"
    // the pipeline calls generate from several threads at once
    val requests = CopyOnWriteArrayList<Pair<String, ReferenceImage?>>()
    val prompts get() = requests.map { it.first }
    val shapes = CopyOnWriteArrayList<AspectRatio>() // the shape each call was for

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        requests += prompt to reference
        shapes += ratio

        if (failFor != null && failFor in prompt)
            throw ImageGenerationException("the model refused")

        return png(2048)
    }
}

@Tag("slow")
class PipelineTest {
    @TempDir
    lateinit var dir: Path

    private val assets get() = LocalStorage(dir.resolve("assets"))
    private val output get() = LocalStorage(dir.resolve("output"))

    private fun run(
        brief: Brief = exampleBrief,
        generator: ImageGenerator = PlaceholderImageGenerator(),
        mode: HeroMode = HeroMode.SINGLE,
        formats: List<Format> = threeFormats,
        template: Template? = null,
        events: (PipelineEvent) -> Unit = {}
    ): RunReport = runBlocking {
        val config = if (template == null) {
            PipelineConfig(exampleBrandKit, assets, output, generator, mode, formats = formats, events = events)
        } else {
            PipelineConfig(
                exampleBrandKit,
                assets,
                output,
                generator,
                mode,
                template = template,
                formats = formats,
                events = events
            )
        }

        runPipeline(brief, config)
    }

    private fun templateNamed(id: String) = builtInTemplate(id)!!
    private val everyShape = AspectRatio.entries.toSet()

    private fun outputFiles(): Set<String> = Files.walk(dir.resolve("output")).use { paths ->
        paths
            .filter(Files::isRegularFile)
            .map { dir.resolve("output").relativize(it).joinToString("/") }
            .toList()
            .toSet()
    }

    @Test
    fun `the example brief produces every default format, each with its document, and the two report files`() {
        run(formats = builtInFormats().filter { it.inDefaultSet })
        val creatives = listOf(CITRUS, CHOCOLATE).flatMap { product ->
            builtInFormats().filter { it.inDefaultSet }.flatMap { format ->
                listOf("en", "es-MX").flatMap { locale ->
                    listOf("png", "json").map { "summer-refresh/$product/${format.id}/$locale.$it" }
                }
            }
        }
        val expected = buildSet {
            addAll(creatives)
            add("summer-refresh/report.json")
            add("summer-refresh/report.html")
        }
        assertEquals(122, expected.size)
        assertEquals(expected, outputFiles())
    }

    @Test
    fun `the report lists twelve creatives and the placeholder warning`() {
        val report = run()
        assertEquals(12, report.creatives.size)
        assertContains(report.warnings, "2 placeholder image(s) used: the placeholder generator ran (chosen for the run, or because no image API key is set)")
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
    fun `per-ratio mode calls the generator once per product and shape that some format uses, and no other`() {
        val generator = FakeGenerator()
        val report = run(generator = generator, mode = HeroMode.PER_RATIO)
        val used = report.creatives.map { it.heroShape }.toSet()
        // The three formats put the heroes of the diagonal template in two different shapes, so each product is
        // generated twice.
        assertEquals(2, used.size, used.toString())
        assertEquals(used, generator.shapes.map { it.label }.toSet())
        assertEquals(2 * used.size, generator.prompts.size)
        used.forEach { shape -> assertEquals(2, generator.shapes.count { it.label == shape }, shape) }
        assertEquals(used, report.creatives.map { it.heroShape }.toSet())
    }

    @Test
    fun `a template whose heroes all take one shape makes one generator call per product, and its events follow`() {
        val generator = FakeGenerator()
        val events = CopyOnWriteArrayList<PipelineEvent>()
        val report = run(
            generator = generator, mode = HeroMode.PER_RATIO, template = templateNamed("orbit"),
            formats = builtInFormats().filter { it.inDefaultSet }, events = { events += it }
        )
        assertEquals(2, generator.prompts.size)
        assertEquals(listOf(AspectRatio.SQUARE, AspectRatio.SQUARE), generator.shapes.toList())
        assertEquals(setOf("1:1"), report.creatives.map { it.heroShape }.toSet())
        assertEquals(listOf("1:1", "1:1"), events.filterIsInstance<PipelineEvent.HeroStarted>().map { it.shape })
        assertEquals(listOf("1:1", "1:1"), events.filterIsInstance<PipelineEvent.HeroResolved>().map { it.shape })
    }

    @Test
    fun `a template and format list that need all three shapes make three generator calls per product`() {
        val generator = FakeGenerator()
        val report = run(
            generator = generator, mode = HeroMode.PER_RATIO, template = templateNamed("diagonal"),
            formats = builtInFormats().filter { it.inDefaultSet }
        )
        assertEquals(6, generator.prompts.size)
        assertEquals(everyShape.map { it.label }.toSet(), report.creatives.map { it.heroShape }.toSet())
    }

    @Test
    fun `a format list that needs one shape makes one generator call per product`() {
        val generator = FakeGenerator()
        run(
            generator = generator,
            mode = HeroMode.PER_RATIO,
            template = templateNamed("orbit"),
            formats = threeFormats.take(1)
        )
        assertEquals(2, generator.prompts.size)
    }

    @Test
    fun `single mode generates the square once per product whatever the template and formats`() {
        val single = FakeGenerator()
        run(
            generator = single,
            mode = HeroMode.SINGLE,
            template = templateNamed("diagonal"),
            formats = builtInFormats().filter { it.inDefaultSet }
        )
        assertEquals(listOf(AspectRatio.SQUARE, AspectRatio.SQUARE), single.shapes.toList())
    }

    @Test
    fun `a later run with another template generates only the shapes it newly needs and reuses the rest`() {
        val formats = builtInFormats().filter { it.id in setOf("social-square", "leaderboard") }
        val first = FakeGenerator()
        // Orbit puts every hero in the square.
        val firstReport = run(
            generator = first,
            mode = HeroMode.PER_RATIO,
            template = templateNamed("orbit"),
            formats = formats
        )
        assertEquals(2, first.prompts.size)
        assertEquals(2, firstReport.imagesGenerated)
        val needed = heroShapesNeeded(templateNamed("arch"), formats, everyShape)
        assertTrue(
            AspectRatio.SQUARE in needed && needed.size > 1,
            "this case needs arch to use the square and another shape here, but uses $needed"
        )
        val second = FakeGenerator()
        val secondReport = run(
            generator = second,
            mode = HeroMode.PER_RATIO,
            template = templateNamed("arch"),
            formats = formats
        )
        val fresh = needed - AspectRatio.SQUARE
        assertEquals(2 * fresh.size, second.prompts.size)
        assertEquals(fresh.map { it.label }.toSet(), second.shapes.map { it.label }.toSet())
        assertEquals(2, secondReport.imagesReused)
        assertEquals(2 * fresh.size, secondReport.imagesGenerated)
    }

    @Test
    fun `one supplied hero used for several shapes is one reused image, and a generated one counts for each file`() {
        assets.write("$CITRUS/hero.png", png(2048))
        val generator = FakeGenerator()
        val report = run(generator = generator, mode = HeroMode.PER_RATIO)
        val shapes = report.creatives.map { it.heroShape }.toSet().size
        assertEquals(2, shapes)
        assertEquals(1, report.imagesReused)
        assertEquals(shapes, report.imagesGenerated)
        assertEquals(shapes, generator.prompts.size)
        // A second run finds each generated file again: the supplied file and the generated ones, one count for each
        // file.
        assertEquals(1 + shapes, run(generator = FakeGenerator(), mode = HeroMode.PER_RATIO).imagesReused)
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
    fun `every language the brief has text for is produced, English first, and one the market lacks says so`() {
        val report = run(
            exampleBrief.copy(
                translations = linkedMapOf(
                    "es-MX" to "Refresca tu día",
                    "fr-FR" to "Rafraîchis ton quotidien",
                    "de-DE" to "Erfrische deinen Alltag"
                )
            )
        )
        assertEquals(6 * 4, report.creatives.size)
        assertEquals(listOf("en", "es-MX", "fr-FR", "de-DE"), report.creatives.map { it.locale }.distinct())
        assertTrue(report.warnings.none { it.startsWith("no translation for") }, report.warnings.toString())
        val lacking = run(exampleBrief.copy(translations = mapOf("fr-FR" to "Rafraîchis ton quotidien")))
        assertEquals(listOf("en", "fr-FR"), lacking.creatives.map { it.locale }.distinct())
        assertContains(lacking.warnings, "no translation for es-MX: not produced")
    }

    @Test
    fun `a market tag in another letter case than its translation is not reported missing`() {
        val report = run(exampleBrief.copy(market = exampleBrief.market.copy(locale = "es-mx")))
        assertEquals(listOf("en", "es-MX"), report.creatives.map { it.locale }.distinct())
        assertTrue(report.warnings.none { it.startsWith("no translation for") }, report.warnings.toString())
    }

    @Test
    fun `a message that cannot be laid out in any format becomes failures, not an exception`() {
        // One word far wider than any column, whatever the size the headline is squeezed to: words are never split.
        val report = run(exampleBrief.copy(message = "W".repeat(300)))
        assertEquals(6, report.failures.size)
        assertTrue(report.failures.all { it.startsWith("product ") && " en: " in it })
        assertTrue(report.creatives.all { it.locale == "es-MX" })
    }

    @Test
    fun `a small supplied hero is judged where it is drawn, with a warning where its window enlarges it a lot and none where it does not`() {
        assets.write("$CITRUS/hero.png", detailedPng(100))
        val formats = builtInFormats().filter { it.id in setOf("social-square", "story", "leaderboard", "mobile-banner") }
        val report = run(generator = FakeGenerator(), formats = formats)
        // The run no longer measures the hero against a fixed output size; each creative's own check does.
        assertTrue(report.warnings.none { "smaller than" in it }, report.warnings.toString())
        fun status(format: String) = report.creatives.filter { it.product == CITRUS && it.format == format }
            .map { c -> c.outcomes.single { it.check == "image_resolution" }.status }.toSet()
        // A 100 px picture in a window of several hundred pixels is enlarged far past 1.5 times.
        assertEquals(setOf(Status.WARNING), status("social-square"))
        assertEquals(setOf(Status.WARNING), status("story"))
        // The strips' windows are 136 px or less in height, so the enlargement stays under the 1.5 times limit.
        assertTrue(Status.WARNING !in status("leaderboard"), status("leaderboard").toString())
        assertTrue(Status.WARNING !in status("mobile-banner"), status("mobile-banner").toString())
        // The other product has a generated 2048 px picture, which never needs enlarging.
        assertTrue(report.creatives.filter { it.product == CHOCOLATE }.all { c -> c.outcomes.single { it.check == "image_resolution" }.status == Status.PASS })
    }

    private val referenceWarning = "product $CITRUS: the reference photo was not used, as the fake generator cannot take one"
    private val referenceIntro = "The attached photograph shows the product."

    @Test
    fun `a generator that uses references is handed the photo and the with-reference prompt`() {
        val photo = png(8)
        assets.write("$CITRUS/reference.png", photo)
        val generator = FakeGenerator(usesReference = true)
        val report = run(generator = generator)
        val (citrusPrompt, citrusReference) = generator.requests.single { "Citrus Sparkling Water" in it.first }
        assertTrue(citrusPrompt.startsWith(referenceIntro), citrusPrompt)
        assertContentEquals(photo, assertNotNull(citrusReference).bytes)
        assertEquals("image/png", citrusReference.mimeType)
        assertTrue(report.warnings.none { "reference photo" in it })
    }

    private val logoIntro = "The attached image is the brand's logo."

    @Test
    fun `a product without a reference photo is handed the brand's logo and the logo prompt, not the photo prompt`() {
        assets.write(
        "$CITRUS/reference.png",
        png(8)
    )
        val generator = FakeGenerator(usesReference = true)
        run(generator = generator)
        val (chocolatePrompt, chocolateReference) = generator.requests.single { "Sea Salt Dark Chocolate" in it.first }
        assertTrue(chocolatePrompt.startsWith(logoIntro), chocolatePrompt)
        assertFalse(chocolatePrompt.startsWith(referenceIntro), chocolatePrompt)
        assertContentEquals(
            assertNotNull(logoReference(exampleBrandKit.logo)).bytes,
            assertNotNull(chocolateReference).bytes
        )
        val (citrusPrompt, _) = generator.requests.single { "Citrus Sparkling Water" in it.first }
        assertTrue(citrusPrompt.startsWith(referenceIntro), "the product with a photo keeps the photo prompt: $citrusPrompt")
    }

    @Test
    fun `a generator that takes no reference gets the original prompt and no reference, logo or photo`() {
        assets.write("$CITRUS/reference.png", png(8))
        val generator = FakeGenerator(usesReference = false)
        run(generator = generator)
        generator.requests.forEach { (prompt, reference) ->
            assertFalse(prompt.startsWith(referenceIntro) || prompt.startsWith(logoIntro), prompt)
            assertNull(reference)
        }
    }

    @Test
    fun `the report marks only the creatives made from a reference photo`() {
        assets.write("$CITRUS/reference.png", png(8))
        val report = run(generator = FakeGenerator(usesReference = true))
        val citrus = report.creatives.filter { it.product == CITRUS }
        assertEquals(6, citrus.size)
        assertTrue(citrus.all { it.heroFromReference })
        assertTrue(report.creatives.filter { it.product == CHOCOLATE }.none { it.heroFromReference })
    }

    @Test
    fun `a second run finds the image made from the reference photo and still marks it`() {
        assets.write("$CITRUS/reference.png", png(8))
        val generator = FakeGenerator(usesReference = true)
        run(generator = generator)
        val second = run(generator = generator)
        assertEquals(2, generator.requests.size)
        assertTrue(second.creatives.filter { it.product == CITRUS }.all { it.heroFromReference })
        assertTrue(
            second.creatives.filter { it.product == CITRUS }.all { it.heroSource == HeroSource.GENERATED_EARLIER }
        )
    }

    @Test
    fun `a generator that cannot use references warns once per product in per-ratio mode and is given none`() {
        assets.write("$CITRUS/reference.png", png(8))
        val generator = FakeGenerator()
        val report = run(generator = generator, mode = HeroMode.PER_RATIO)
        // Two products, each in the two shapes that the three formats use with the diagonal template.
        assertEquals(4, generator.requests.size)
        assertEquals(1, report.warnings.count { it == referenceWarning })
        assertEquals(1, report.warnings.count { "reference photo" in it })
        assertTrue(generator.requests.all { it.second == null })
        assertTrue(report.creatives.none { it.heroFromReference })
    }

    @Test
    fun `no warning appears when no product has a reference photo`() {
        val report = run(generator = FakeGenerator())
        assertTrue(report.warnings.none { "reference photo" in it })
    }

    @Test
    fun `a product with a supplied hero and a reference photo uses the hero, does not warn and does not generate`() {
        listOf(CITRUS, CHOCOLATE).forEach { assets.write("$it/hero.png", png(2048)) }
        assets.write("$CITRUS/reference.png", png(8))
        listOf(false, true).forEach { usesReference ->
            val generator = FakeGenerator(usesReference = usesReference)
            val report = run(generator = generator)
            assertTrue(generator.requests.isEmpty())
            assertTrue(report.warnings.none { "reference photo" in it })
            assertTrue(report.creatives.all { it.heroSource == HeroSource.SUPPLIED && !it.heroFromReference })
        }
    }

    @Test
    fun `each creative's document is saved beside its image, decodes, validates and names its origin`() {
        val report = run()
        report.creatives.forEach { c ->
            val doc = decodeDocument(Files.readString(dir.resolve("output/summer-refresh/${c.document}")))
            assertEquals(emptyList(), validateDocument(doc))
            assertEquals(c.format, doc.origin!!.formatId)
            assertEquals(c.product, doc.origin.productId)
            assertEquals(c.locale, doc.origin.locale)
            assertEquals(c.template, doc.origin.templateId)
            assertEquals(c.size, "${doc.artboard.width}x${doc.artboard.height}")
            val image = ImageIO.read(dir.resolve("output/summer-refresh/${c.file}").toFile())
            assertEquals(doc.artboard.width to doc.artboard.height, image.width to image.height)
        }
    }

    @Test
    fun `the report names the template and the formats, and a placeholder hero blocks every creative that uses it`() {
        val report = run()
        assertEquals("diagonal", report.template)
        assertEquals(threeFormats.map { it.id }, report.formats)
        assertTrue(report.creatives.all { it.worst == Status.BLOCKING })
        assertTrue(report.creatives.all { c -> c.outcomes.any { it.check == "placeholder_image" && it.status == Status.BLOCKING } })
    }

    @Test
    fun `a real hero is not blocked, and the example brand's own checks pass on it`() {
        listOf(
        CITRUS,
        CHOCOLATE
    ).forEach { assets.write("$it/hero.png", png(2048)) }
        val report = run(generator = FakeGenerator())
        assertTrue(
            report.creatives.none { c -> c.outcomes.any { it.status == Status.BLOCKING } },
            report.creatives.flatMap { it.outcomes }.filter { it.status == Status.BLOCKING }.toString()
        )
        // A check that cannot be made on a photograph is told as not checked, which is not a finding: these two are the only ones the example brand's creatives carry.
        val notMade = setOf("product_safe_area", "logo_readable")
        val told = report.creatives.flatMap { it.outcomes }.filter { it.status > Status.INFO }
        assertTrue(report.creatives.all { it.worst <= Status.NOT_CHECKED }, told.toString())
        assertTrue(told.all { it.status == Status.NOT_CHECKED && it.check in notMade }, told.toString())
    }

    @Test
    fun `every template makes every creative of the brief without a layout failure`() {
        builtInTemplates().forEach { template ->
            val report = runBlocking {
                runPipeline(
                    exampleBrief,
                    PipelineConfig(
                        exampleBrandKit,
                        assets,
                        output,
                        PlaceholderImageGenerator(),
                        HeroMode.SINGLE,
                        template = template,
                        formats = threeFormats
                    )
                )
            }
            assertEquals(template.id, report.template)
            assertEquals(12, report.creatives.size, template.id)
            assertEquals(emptyList(), report.layoutFailures)
            assertTrue(report.creatives.all { it.template == template.id })
        }
    }

    @Test
    fun `a custom size makes a custom format with its own folder`() {
        run(formats = listOf(customFormat(600, 300)))
        assertTrue(outputFiles().contains("summer-refresh/$CITRUS/custom-600x300/en.png"))
        assertTrue(outputFiles().contains("summer-refresh/$CITRUS/custom-600x300/es-MX.json"))
    }

    @Test
    fun `each format takes the generated hero shape nearest to its window, and in single mode always the square`() {
        val formats = builtInFormats().filter { it.inDefaultSet }
        val template = builtInTemplates().single { it.id == "diagonal" }
        val perRatio = run(mode = HeroMode.PER_RATIO, formats = formats)
        perRatio.creatives.forEach { c ->
            val format = formats.single { it.id == c.format }
            val window = heroWindowAspect(template, format)!!
            assertEquals(heroShapeFor(window, AspectRatio.entries.toSet()).label, c.heroShape, c.format)
        }
        assertTrue(perRatio.creatives.map { it.heroShape }.toSet().size > 1, "per-ratio mode used more than one shape")
        assertTrue(run(formats = formats).creatives.all { it.heroShape == "1:1" })
    }

    @Test
    fun `a long message that the layout can squeeze makes creatives that say so, not failures`() {
        val events = CopyOnWriteArrayList<PipelineEvent>()
        // A headline of thirty words needs a smaller size than the layouts ask for in the square and the story; it is
        // set smaller, and says so.
        val long = exampleBrief.copy(message = "refresh ".repeat(30))
        val roomy = threeFormats.filter { it.id in setOf("social-square", "story") }
        val report = runBlocking {
            runPipeline(
                long,
                PipelineConfig(
                    exampleBrandKit,
                    assets,
                    output,
                    PlaceholderImageGenerator(),
                    HeroMode.SINGLE,
                    formats = roomy,
                    events = { events += it }
                )
            )
        }
        assertEquals(emptyList(), report.failures)
        assertEquals(emptyList(), report.layoutFailures)
        assertEquals(8, report.creatives.size)
        assertEquals(8, events.filterIsInstance<PipelineEvent.CreativeDone>().size)
        val squeezed = events
            .asSequence()
            .filterIsInstance<PipelineEvent.CreativeDone>()
            .mapNotNull { it.document?.origin }
            .filter { it.squeezed.isNotEmpty() }
            .toList()
        assertTrue(squeezed.isNotEmpty(), "the long headline is squeezed in at least one format")
        assertTrue(squeezed.all { origin -> origin.squeezed.all { it.slot == "headline" && it.size < it.minimum } })
        // The review says so, once per squeezed creative.
        assertTrue(
            report.creatives.any { c -> c.outcomes.any { it.check == "text_squeezed" && it.status == Status.WARNING } }
        )
    }

    @Test
    fun `a layout that cannot place a creative is a failure line, a layout failure and an event, and the run goes on`() {
        val events = CopyOnWriteArrayList<PipelineEvent>()
        val long = exampleBrief.copy(message = "W".repeat(300))
        val report = runBlocking {
            runPipeline(
                long,
                PipelineConfig(
                    exampleBrandKit,
                    assets,
                    output,
                    PlaceholderImageGenerator(),
                    HeroMode.SINGLE,
                    formats = threeFormats,
                    events = { events += it }
                )
            )
        }
        assertEquals(6, report.layoutFailures.size)
        assertTrue(report.layoutFailures.all { it.slot == "headline" && it.locale == "en" })
        assertEquals(6, report.failures.size)
        assertEquals(6, events.filterIsInstance<PipelineEvent.CreativeFailed>().size)
        assertEquals(6, events.filterIsInstance<PipelineEvent.CreativeDone>().size)
    }

    @Test
    fun `events tell the stages in order, each hero and each creative`() {
        val events = CopyOnWriteArrayList<PipelineEvent>()
        val report = runBlocking {
            runPipeline(
                exampleBrief,
                PipelineConfig(
                    exampleBrandKit,
                    assets,
                    output,
                    FakeGenerator(),
                    HeroMode.SINGLE,
                    formats = threeFormats,
                    events = { events += it }
                )
            )
        }
        val stages = events.filterIsInstance<PipelineEvent.StageStarted>().map { it.stage }
        assertEquals(Stage.entries, stages)
        assertEquals(Stage.entries, events.filterIsInstance<PipelineEvent.StageFinished>().map { it.stage })
        assertEquals(2, events.filterIsInstance<PipelineEvent.HeroStarted>().size)
        val resolved = events.filterIsInstance<PipelineEvent.HeroResolved>()
        assertEquals(2, resolved.size)
        assertTrue(resolved.all { it.source == HeroSource.GENERATED_NOW && it.key != null && it.shape == "1:1" })
        val done = events.filterIsInstance<PipelineEvent.CreativeDone>()
        assertEquals(report.creatives.map { it.file }.toSet(), done.map { it.file }.toSet())
        assertTrue(done.all { it.document != null })
        // A hero starts before it resolves.
        assertTrue(events.indexOfFirst { it is PipelineEvent.HeroStarted } < events.indexOfFirst { it is PipelineEvent.HeroResolved })
    }

    @Test
    fun `a legal flag emits the event and writes nothing but the report, and stops before the heroes`() {
        val events = CopyOnWriteArrayList<PipelineEvent>()
        val generator = FakeGenerator()
        runBlocking {
            runPipeline(
                exampleBrief.copy(message = "Get it free"),
                PipelineConfig(
                    exampleBrandKit,
                    assets,
                    output,
                    generator,
                    HeroMode.SINGLE,
                    formats = threeFormats,
                    events = { events += it }
                )
            )
        }
        assertEquals(1, events.filterIsInstance<PipelineEvent.LegalFlagged>().size)
        assertTrue(generator.prompts.isEmpty())
        assertTrue(events.none { it is PipelineEvent.HeroStarted || it is PipelineEvent.CreativeDone })
    }

    private fun customContent(cta: String?, legal: String?, eyebrow: String? = null) = ContentSource { product: Product, locale: String, message: LocalizedMessage ->
        CreativeContent(product.id, locale, message.text, eyebrow = eyebrow, cta = cta, legal = legal)
    }

    private fun runWith(content: ContentSource, generator: ImageGenerator = FakeGenerator()): RunReport = runBlocking {
        runPipeline(
            exampleBrief,
            PipelineConfig(
                exampleBrandKit,
                assets,
                output,
                generator,
                HeroMode.SINGLE,
                formats = threeFormats,
                content = content
            )
        )
    }

    @Test
    fun `the legal check reads the call to action, the legal line, the eyebrow and every badge line, not only the message`() {
        listOf(
            customContent(cta = "Get it free", legal = null) to "free",
            customContent(cta = null, legal = "A cure for all") to "cure",
            customContent(cta = null, legal = null, eyebrow = "Guaranteed fresh") to "guaranteed"
        ).forEach { (content, word) ->
            val generator = FakeGenerator()
            val report = runWith(content, generator)
            assertTrue(word in report.legalFlags.map { it.word }, word)
            assertTrue(report.creatives.isEmpty() && generator.prompts.isEmpty(), word)
        }
        val badged = ContentSource { product, locale, message -> CreativeContent(product.id, locale, message.text, badge = listOf("100% free")) }
        assertEquals(listOf("free"), runWith(badged).legalFlags.map { it.word }.distinct())
    }

    @Test
    fun `a locale with no call to action and no legal line is warned about once`() {
        val report = runWith(customContent(null, null))
        assertEquals(
            listOf("en", "es-MX").map { "no call to action or legal line for $it: add adCopy[\"$it\"] to brand.json" },
            report.warnings.filter { "no call to action" in it }
        )
    }

    @Test
    fun `a caller's own picture source answers the hero references it chose`() {
        val own = png(2048).let { ImageIO.read(ByteArrayInputStream(it)) }
        val config = PipelineConfig(
            exampleBrandKit, assets, output, FakeGenerator(), HeroMode.SINGLE, formats = threeFormats,
            heroRef = { productId, _, _ -> "asset-$productId" },
            images = { ref -> if (ref.startsWith("asset-")) own else null }
        )
        val report = runBlocking { runPipeline(exampleBrief, config) }
        assertEquals(12, report.creatives.size)
        assertTrue(
            report.creatives.none { c -> c.outcomes.any { it.check == "missing_image" && it.status != Status.PASS } }
        )
        val doc = decodeDocument(
            Files.readString(dir.resolve("output/summer-refresh/${report.creatives.first().document}"))
        )
        assertEquals(
            "asset-${report.creatives.first().product}",
            (doc.layers.single { it.id == "hero" } as Layer.Image).asset
        )
    }

    @Test
    fun `the compose stage of the example takes seconds, not minutes`() {
        val report = run(formats = builtInFormats().filter { it.inDefaultSet })
        assertEquals(60, report.creatives.size)
        assertTrue(report.composeMs < 30_000, "compose took ${report.composeMs} ms")
    }
}
