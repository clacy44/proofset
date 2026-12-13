package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.bandRider
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.diagonalSeam
import io.github.clacy44.creative.pipeline.template.plan.compiler.straightSeam
import io.github.clacy44.creative.pipeline.template.plan.compiler.stripRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.withBanners
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The seven banner sizes of two plans, once with the wide and the strip the plan writes (a row of the class laws' tables)
 * and once with the family's banners, for a person to look at beside the references. The seeded brand and its cut-out
 * product, over its backdrop, as the seeded campaigns show it. Written to
 * build/banner-sheets/banners-<name>-written.png and banners-<name>-family.png; nothing is asserted about pixels.
 */
@Tag("slow")
class BannerSheetTest {
    private val folder: Path = Path.of("build/banner-sheets")
    private val example = splitExamples.first { it.brand === exampleBrands.first() }

    private fun tilesOf(plan: LayoutPlan): List<SheetTile> {
        val template = compiled(plan)

        return builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP }.map { format ->
            when (val result = buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts)) {
                is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
                is BuildResult.Built -> SheetTile(
                    format,
                    renderDocument(result.document, example.context("en"), 1.0).image,
                    result.document.origin?.dropped?.joinToString { "left out: ${it.slot}" }.orEmpty()
                )
            }
        }
    }

    @Test
    fun `two plans, one with a straight split and one with a diagonal seam and a band, are drawn at the seven banner sizes, written and as the family's`() {
        Files.createDirectories(folder)
        val written = mapOf(
            "straight" to basePlan.withBanners(wideRow(4, straightSeam), stripRow(2, straightSeam)),
            "diagonal" to basePlan.withBanners(
                wideRow(5, diagonalSeam, listOf(bandRider)),
                stripRow(2, diagonalSeam, listOf(bandRider))
            )
        )

        for ((name, plan) in written) {
            for ((kind, drawn) in listOf("written" to plan, "family" to plan.withBanners(null, null))) {
                val tiles = tilesOf(drawn)
                assertTrue(tiles.size == 7, "the seven banner sizes: ${tiles.size}")
                val file = folder.resolve("banners-$name-$kind.png")
                writeFlat(file, contactSheet(listOf(SheetSection("$name, $kind banners", tiles))))
                assertTrue(Files.size(file) > 5_000, "$name $kind is a picture")
            }
        }
    }
}
