package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

private val larkwell = loadBrief(Path.of("examples/larkwell/brief.json"))
private val twoFormats = builtInFormats().filter { it.id in setOf("social-square", "leaderboard") }

/** Counts the pictures it is asked for. */
private class CountingGenerator : ImageGenerator {
    override val id = "counting"
    val shapes = CopyOnWriteArrayList<AspectRatio>()

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        shapes += ratio
        return withContext(Dispatchers.Default) {
            ByteArrayOutputStream()
                .also { ImageIO.write(BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB), "png", it) }
                .toByteArray()
        }
    }
}

/**
 * The run in two calls: prepareRun (the copy, the legal check, the hero pictures) and finishRun (the creatives and the
 * report). A prepared run may be finished in another template when every format uses the one hero.
 */
class PipelineSplitTest {
    @TempDir
    lateinit var dir: Path

    private fun config(
        folder: String,
        generator: ImageGenerator,
        mode: HeroMode = HeroMode.SINGLE,
        template: String = "arch",
        events: (PipelineEvent) -> Unit = {}
    ) =
        PipelineConfig(
            exampleBrandKit,
            LocalStorage(dir.resolve("$folder-assets")),
            LocalStorage(dir.resolve(folder)),
            generator,
            mode,
            template = builtInTemplate(template)!!,
            formats = twoFormats,
            events = events
        )

    @Test
    fun `a prepared run finished in another template makes every creative in it, and generates once for each product`() {
        val generator = CountingGenerator()
        val report = runBlocking {
            val prepared = prepareRun(larkwell, config("out", generator))
            assertEquals(larkwell.products.size, generator.shapes.size)
            assertEquals(setOf(AspectRatio.SQUARE), prepared.heroes.keys.map { it.second }.toSet())
            finishRun(prepared, builtInTemplate("diagonal")!!)
        }
        assertEquals("diagonal", report.template)
        assertTrue(report.creatives.isNotEmpty())
        assertEquals(setOf("diagonal"), report.creatives.map { it.template }.toSet())
        assertEquals(larkwell.products.size, generator.shapes.size, "finishing generates nothing")
        assertEquals(larkwell.products.size, report.imagesGenerated)
    }

    @Test
    fun `a prepared run of per-ratio heroes is not finished in another template, and nothing is made`() {
        val generator = CountingGenerator()
        val events = CopyOnWriteArrayList<PipelineEvent>()
        runBlocking {
            val prepared = prepareRun(larkwell, config("out", generator, HeroMode.PER_RATIO, events = { events += it }))
            val calls = generator.shapes.size
            val seen = events.size
            assertFailsWith<IllegalArgumentException> { finishRun(prepared, builtInTemplate("diagonal")!!) }
            assertEquals(calls, generator.shapes.size)
            assertEquals(seen, events.size, "nothing was started")
            assertEquals("arch", finishRun(prepared).template)
        }
    }
}
