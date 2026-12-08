package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.BuildResult
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.limitCopy
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * The golden file of the boxes the example brands are laid out in; written by the run that has
 * LOGO_FLOOR_WRITE_GOLDEN=1 and read by every other.
 */
internal val logoFloorGolden: Path = Path.of("src/test/resources/logo-floor/example-boxes.txt")

private fun Double.box() = String.format(Locale.ROOT, "%.3f", this)

private fun describe(layer: Layer): String =
    "${layer.id}@${layer.x.box()},${layer.y.box()},${layer.width.box()},${layer.height.box()}" + ((layer as? LogoLayer)?.let { ":${it.variant}" } ?: "")

/** One line for one build: where it was built and every layer's box in layer order, or the reason it was refused. */
internal fun snapshotLine(where: String, result: BuildResult): String = when (result) {
    is Built -> "$where | " + result.document.layers.joinToString(" ") { describe(it) }
    is Failed -> "$where | REFUSED ${result.failure.slot}: ${result.failure.reason}"
}

/**
 * Every layer box of every standard design at every default size, for both example brands in both locales, with the
 * example words and with the words at the limits of the interface, under [tokens] (the brand's own unless a test sets
 * others). One line per build, in a fixed order.
 */
internal fun exampleBoxSnapshot(tokens: (ExampleBrand) -> BrandTokens = { it.tokens }): List<String> = buildList {
    val formats = builtInFormats().filter { it.inDefaultSet }
    for (template in builtInTemplates()) for (format in formats) for (brand in exampleBrands) for (locale in exampleLocales) {
        val example = brand.content(brand.products.first(), locale)
        for ((copy, content) in listOf("example" to example, "limit" to limitCopy(example))) {
            add(
                snapshotLine(
                    "${template.id} ${format.id} ${brand.id} $locale $copy",
                    buildDocument(template, format, content, tokens(brand), exampleFonts)
                )
            )
        }
    }
}

internal fun readLogoFloorGolden(): List<String> = Files.readAllLines(logoFloorGolden)
