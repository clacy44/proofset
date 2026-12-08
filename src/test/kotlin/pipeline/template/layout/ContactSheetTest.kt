package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.DerivedFont
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.Pairing
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.under
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * Renders every template at every preset for both example brands and both locales, with the real example pictures, and
 * lays each (template, brand, locale) out on one contact sheet under build/contact-sheet/, plus one PNG per
 * creative at full size under .../full/. The pictures are the way the owner's bar is judged: a person looks at them.
 *
 * Environment (for tuning only; the default writes everything): CONTACT_TEMPLATES (comma-separated ids),
 * CONTACT_BRANDS, CONTACT_LOCALES, CONTACT_FULL=0 to skip the full-size files, CONTACT_FONT=inter to set every brand in
 * the derived default font (Inter 600, as a studio brand with no typography gets it); the files then end in -inter.
 */
@Tag("slow")
class ContactSheetTest {
    private val out: Path = Path.of("build/contact-sheet")

    private fun env(name: String): Set<String>? = System
        .getenv(name)
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.toSet()

    @Test
    fun `contact sheets of every template, brand and locale are written`() {
        val onlyTemplates = env("CONTACT_TEMPLATES")
        val onlyBrands = env("CONTACT_BRANDS")
        val onlyLocales = env("CONTACT_LOCALES")
        val fullSize = System.getenv("CONTACT_FULL") != "0"
        val derived = System.getenv("CONTACT_FONT") == "inter"
        // CONTACT_PAIRING="<display family>:<weight>,<text family>:<weight>" sets the brand's typography, e.g.
        // "Playfair Display:900,Inter:400".
        val pairing = System.getenv("CONTACT_PAIRING")?.takeIf { it.isNotBlank() }?.split(",")?.map { part ->
            part.substringBeforeLast(":").trim() to part.substringAfterLast(":").trim().toInt()
        }?.let { (display, text) -> Pairing("${display.first} ${display.second} / ${text.first} ${text.second}", FontRef(display.first, display.second), FontRef(text.first, text.second)) }
        val suffix = if (derived) "-inter" else if (pairing != null) "-" + pairing.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') else ""
        Files.createDirectories(out.resolve("full"))
        Files.createDirectories(out.resolve("view"))
        val formats = builtInFormats()
        val written = mutableListOf<Path>()
        val failed = mutableListOf<String>()
        for (template in builtInTemplates().filter { onlyTemplates == null || it.id in onlyTemplates }) {
            for (brand in exampleBrands.filter { onlyBrands == null || it.id in onlyBrands }) {
                for (locale in exampleLocales.filter { onlyLocales == null || it in onlyLocales }) {
                    val name = "${template.id}-${brand.id}-$locale$suffix"
                    val font = if (derived) DerivedFont(brand) else null
                    val tokens = font?.tokens ?: pairing?.let { brand.under(it) } ?: brand.tokens
                    val fonts = font?.fonts ?: exampleFonts
                    val context = font?.context(locale) ?: RenderContext(tokens, fonts, brand.images, Locale.forLanguageTag(locale))
                    val sections = brand.products.map { product ->
                        val tiles = formats.map { format ->
                            val content = brand.content(product, locale)
                            when (val result = buildDocument(template, format, content, tokens, fonts)) {
                                is Failed -> {
                                    failed += "$name ${product.id} ${format.id}: ${result.failure.reason}"
                                    SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
                                }
                                is Built -> {
                                    val image = renderDocument(result.document, context, 1.0).image
                                    if (fullSize) {
                                        writeFlat(out.resolve("full/$name-${product.id}-${format.id}.png"), image)
                                    }
                                    val origin = result.document.origin!!
                                    val left = origin.dropped.joinToString { it.slot }
                                    val squeezed = origin.squeezed.joinToString { it.slot }
                                    SheetTile(
                                        format,
                                        image,
                                        listOfNotNull(
                                            left.takeIf { it.isNotEmpty() }?.let { "left out: $it" },
                                            squeezed.takeIf { it.isNotEmpty() }?.let { "squeezed: $it" }
                                        ).joinToString("; ")
                                    )
                                }
                            }
                        }
                        SheetSection(product.name, tiles)
                    }
                    sections.forEachIndexed { i, section ->
                        writeFlat(
                            out.resolve("view/$name-p${i + 1}.png"),
                            contactSheet(listOf(section))
                        )
                    }
                    val path = out.resolve("$name.png")
                    writeFlat(path, contactSheet(sections))
                    written.add(path)
                }
            }
        }
        Files.writeString(out.resolve("failures.txt"), failed.joinToString("\n") + "\n")
        assertTrue(failed.isEmpty(), "formats that could not be laid out:\n" + failed.joinToString("\n"))
        assertTrue(written.all { Files.size(it) > 10_000 }, "every contact sheet has content")
    }
}
