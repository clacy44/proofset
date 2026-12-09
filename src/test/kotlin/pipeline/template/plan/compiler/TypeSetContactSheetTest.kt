package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * Renders the worked Arch plan in each type set for Larkwell, in every preset and each language, one contact sheet per
 * set and language under build/contact-sheet/typesets/, with the real example pictures, and a few sizes of the first
 * product at full size under full/. The pictures are for a person to look at: clipped capitals, a headline gone small
 * or an eyebrow that meets the headline show there.
 */
/**
 * The sizes also written at full size, for the first product: the ones where a type set shows its weight, its capitals
 * and its spacing, or runs out of room.
 */
private val fullSizeFormats = listOf(
    "social-square",
    "half-page",
    "billboard",
    "skyscraper",
    "wide-skyscraper",
    "large-mobile-banner",
    "mobile-banner",
    "medium-rectangle"
)

@Tag("slow")
class TypeSetContactSheetTest {
    private val out: Path = Path.of("build/contact-sheet/typesets")

    @Test
    fun `a contact sheet of the worked arch plan in each type set is written for larkwell`() {
        Files.createDirectories(out)
        val plan = readPlan("src/main/resources/layouts/worked/arch.json")
        val formats = builtInFormats()
        Files.createDirectories(out.resolve("full"))
        val failed = mutableListOf<String>()
        val written = mutableListOf<Path>()

        for (typeSet in TypeSet.entries)
            for (locale in exampleLocales) {
                val template = compiled(plan.copy(typeSet = typeSet), "made-typeset-${typeSet.name.lowercase()}")
                val name = "arch-larkwell-${typeSet.name.lowercase()}-$locale"
                val context = RenderContext(larkwell.tokens, exampleFonts, larkwell.images, Locale.forLanguageTag(locale))
                val sections = larkwell.products.map { product ->
                    val tiles = formats.map { format ->
                        when (val result = buildDocument(template, format, larkwell.content(product, locale), larkwell.tokens, exampleFonts)) {
                            is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}").also { failed += "$name ${product.id} ${format.id}: ${result.failure.reason}" }
                            is BuildResult.Built -> {
                                val origin = checkNotNull(result.document.origin)
                                val note = listOfNotNull(
                                    origin.dropped.joinToString { it.slot }.takeIf { it.isNotEmpty() }?.let { "left out: $it" },
                                    origin.squeezed.joinToString { it.slot }.takeIf { it.isNotEmpty() }?.let { "squeezed: $it" }
                                ).joinToString("; ")
                                val image = renderDocument(result.document, context, 1.0).image

                                if (product == larkwell.products.first() && format.id in fullSizeFormats)
                                    writeFlat(out.resolve("full/$name-${format.id}.png"), image)

                                SheetTile(format, image, note)
                            }
                        }
                    }
                    SheetSection(product.name, tiles)
                }
                val path = out.resolve("$name.png")
                writeFlat(path, contactSheet(sections))
                written.add(path)
            }

        Files.writeString(out.resolve("failures.txt"), failed.joinToString("\n") + "\n")
        assertTrue(failed.isEmpty(), "formats that could not be laid out:\n" + failed.joinToString("\n"))
        assertTrue(written.all { Files.size(it) > 10_000 }, "every contact sheet has content")
    }
}
