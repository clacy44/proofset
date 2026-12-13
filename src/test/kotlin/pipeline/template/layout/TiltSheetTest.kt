package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** Where the sheets are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/tilt-sheets")

/**
 * The tilted copy of two references, the geometric ref-5-red and the bold ref-3-flash: the plan the laws expand from each with its direction
 * asking for a tilted headline, compiled, and built at every built-in size with the seeded brand and the photograph of its first product,
 * as the engine draws it (the level build, or the build with the angle where it keeps all of its conditions). One sheet for each reference,
 * and a table with the rotation and the headline size of each size next to the level build's, and the note of each size that stayed level.
 * The mends and fits of the studio's own pipeline are not run: the sheet shows the engine's decision alone.
 */
@Tag("slow")
class TiltSheetTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val content = brand.content(product, "en").copy(heroSubject = facts.heroSubject())
    private val formats = builtInFormats()

    @Test
    fun `the tilted copies of the geometric and the bold reference are drawn at every size, and at least one size of each is turned`() {
        Files.createDirectories(sheetFolder)

        for (name in listOf("ref-5-red", "ref-3-flash")) {
            val reference = referenceDirections.first { it.file == name }
            val expanded = expandedPlanOf(reference)
            val direction = checkNotNull(expanded.direction)
            val plan = expanded.copy(direction = direction.copy(style = reference.style, type = direction.type.copy(tilt = HeadlineTilt.TILTED)))
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "tilt-$name")).value
            val table = StringBuilder()
            var turned = 0

            val tiles = formats.map { format ->
                val level = (buildDocument(template.planReading(), format, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document
                val built = buildDocument(template, format, content, brand.tokens, exampleFonts)

                when (built) {
                    is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${built.failure.reason}")
                    is BuildResult.Built -> {
                        val headline = built.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
                        val levelSize = level?.layers?.filterIsInstance<Layer.Text>()?.firstOrNull { it.slot == "headline" }?.fontSize
                        val note = built.document.origin?.tiltNote
                        val ink = measureLayer(headline, brand.context("en")).bounds

                        if (headline.rotation != 0.0)
                            turned++

                        val caption = if (headline.rotation != 0.0) "headline ${headline.rotation}°" else note ?: "level"
                        table.appendLine("${format.id} ${format.width}x${format.height}: rotation ${headline.rotation}, headline ${headline.fontSize} px (level $levelSize), ink $ink, note $note")
                        SheetTile(format, renderDocument(built.document, brand.context("en"), 1.0).image, caption)
                    }
                }
            }

            writeFlat(sheetFolder.resolve("tilt-$name.png"), contactSheet(listOf(SheetSection("$name, tilted", tiles))))
            Files.writeString(sheetFolder.resolve("tilt-$name.txt"), table.toString())
            assertTrue(turned >= 1, "$name: at least one size is turned, and the rest say why not:\n$table")
        }
    }
}
