package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * Renders every template at every default size for the gallery brands (GalleryBrands.kt) with stand-in pictures, one
 * contact sheet per (template, brand) under build/gallery-sheet/, and lists the sizes that could not be laid out in
 * failures.txt. It does not fail on a refusal: GalleryLayoutTest holds the layout to that; this test is for looking at
 * the pictures.
 *
 * Environment (for tuning only): GALLERY_TEMPLATES and GALLERY_BRANDS (comma-separated ids), GALLERY_OUT (the folder,
 * default build/gallery-sheet).
 */
@Tag("slow")
class GalleryContactSheetTest {
    private fun env(name: String): Set<String>? = System
        .getenv(name)
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.toSet()

    @Test
    fun `contact sheets of the gallery brands are written`() {
        val onlyTemplates = env("GALLERY_TEMPLATES")
        val onlyBrands = env("GALLERY_BRANDS")
        val out: Path = Path.of(System.getenv("GALLERY_OUT")?.takeIf { it.isNotBlank() } ?: "build/gallery-sheet")
        Files.createDirectories(out)
        val formats = builtInFormats().filter { it.inDefaultSet }
        val written = mutableListOf<Path>()
        val failed = mutableListOf<String>()
        for (template in builtInTemplates().filter { onlyTemplates == null || it.id in onlyTemplates }) {
            for (brand in galleryBrands.filter { onlyBrands == null || it.id in onlyBrands }) {
                val locale = brand.locales.first()
                val context = brand.context(locale)
                val name = "${template.id}-${brand.id}"
                val tiles = formats.map { format ->
                    when (val result = buildDocument(template, format, brand.content(brand.productIds.first(), locale), brand.tokens, exampleFonts)) {
                        is Failed -> {
                            failed += "$name ${format.id}: ${result.failure.reason}"
                            SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
                        }
                        is Built -> SheetTile(format, renderDocument(result.document, context, 1.0).image, "")
                    }
                }
                val path = out.resolve("$name.png")
                writeFlat(path, contactSheet(listOf(SheetSection(brand.kit.brand.name, tiles))))
                written.add(path)
            }
        }
        Files.writeString(out.resolve("failures.txt"), failed.joinToString("\n") + "\n")
        assertTrue(written.isNotEmpty() && written.all { Files.size(it) > 10_000 }, "every contact sheet has content")
    }
}
