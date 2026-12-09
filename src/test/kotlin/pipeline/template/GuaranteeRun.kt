package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import java.util.Locale

/** A set of fonts a brand can end up with: the registry and the tokens that name it. */
internal class FontCase(
    val name: String,
    val fonts: FontRegistry,
    val tokens: (ExampleBrand) -> BrandTokens
)

private fun withFonts(base: BrandTokens, display: FontRef, text: FontRef) =
    BrandTokens(base.colors, display, text, base.logos, base.logoAspects, base.revision)

/**
 * The derived default (Inter SemiBold as family "brand", exactly as FontRegistry.registerBrandFont does) and each
 * bundled family at its heaviest weight, alone.
 */
internal val guaranteeFontCases: List<FontCase> by lazy {
    val bundled = bundledFonts()
    val heaviest = bundled.brandFamilies().filter { it.source == "bundled" }.map { it.family to it.weights.max() }
    check(heaviest.size >= 4) { "expected the four bundled families, found $heaviest" }
    val derived = FontCase("derived default (Inter 600)", DerivedFont(migasol).fonts) { brand -> DerivedFont(brand).tokens }
    // Every family at its lightest and at its heaviest weight for both faces, with all of its weights registered, so
    // that the weight a brand names is shifted onto the template's weights and snapped to what the family has (the
    // engine fits what it writes).
    buildList {
        add(derived)
        typographyPairings.mapTo(this) { pairing ->
            FontCase("typography ${pairing.name}", exampleFonts) { brand -> brand.under(pairing) }
        }
        heaviest.mapTo(this) { (family, weight) ->
            val face = bundled.resolve(FontRef(family, weight), migasol.tokens)
            check(!face.fallback) { "bundled font $family $weight is missing" }
            // Only the heaviest face is registered, so every slot of every template is set in it whatever weight it
            // asks for.
            val registry = FontRegistry().also { it.register(family, weight, false, face.font, "bundled") }
            FontCase("$family $weight", registry) { brand ->
                withFonts(brand.tokens, FontRef(family, weight), FontRef(family, weight))
            }
        }
    }
}

/**
 * [guaranteed]: a failure fails the test; otherwise it is only listed, because the copy is wider than the smallest
 * formats can hold.
 */
internal class CopyCase(
    val name: String,
    val guaranteed: Boolean,
    val content: (ExampleBrand, ExampleProduct, String) -> CreativeContent
)

internal val guaranteeCopyCases = listOf(
    CopyCase("example copy", true) { brand, product, locale -> brand.content(product, locale) },
    // The limits of the interface: headline 40, subheadline 80, button label 18 characters, in the widest letters of
    // ordinary words.
    CopyCase("limit copy", true) { brand, product, locale -> limitCopy(brand.content(product, locale), capitals = true) },
    // The same limits in nothing but capital M and W: wider than a 120 px column can show at the 8 px floor, so listed,
    // not asserted.
    CopyCase("limit copy in capital M and W", false) { brand, product, locale -> limitCopy(brand.content(product, locale), capitals = false) }
)

/** What one run of the guarantee found; every list holds sentences that begin with where the build was. */
internal class GuaranteeRun(
    val built: Int,
    val attempts: Int,
    val failures: List<String>,
    val notGuaranteed: List<String>,
    val problems: List<String>,
    val squeezed: List<String>,
    val dropped: List<String>
)

/**
 * Builds every one of [templates] at every one of [formats] under every font case and copy case, for both example
 * brands and both locales, and measures what comes out. [overlapCases] names the copy cases whose documents must also
 * keep their copy apart (OverlapRules.kt); none, for the run the built-in templates have always had.
 */
internal fun runGuarantee(
    templates: List<Template>,
    formats: List<Format>,
    overlapCases: Set<String> = emptySet()
): GuaranteeRun {
    val failures = mutableListOf<String>()
    val notGuaranteed = mutableListOf<String>()
    val problems = mutableListOf<String>()
    val squeezed = mutableListOf<String>()
    val dropped = mutableListOf<String>()
    var built = 0
    var attempts = 0

    for (font in guaranteeFontCases)
        for (copy in guaranteeCopyCases)
            for (template in templates)
                for (format in formats)
                    for (brand in exampleBrands) {
                        val tokens = font.tokens(brand)

                        for (locale in exampleLocales)
                            for (product in brand.products.take(if (copy.name == "example copy") 2 else 1)) {
                                if (copy.guaranteed)
                                    attempts++

                                val where = "${template.id} ${format.id} ${brand.id} $locale ${product.id} [${font.name}; ${copy.name}]"

                                when (val result = buildDocument(template, format, copy.content(brand, product, locale), tokens, font.fonts)) {
                                    is BuildResult.Failed -> (if (copy.guaranteed) failures else notGuaranteed).add("$where: ${result.failure.slot}: ${result.failure.reason}")
                                    is BuildResult.Built -> {
                                        if (copy.guaranteed)
                                            built++

                                        val doc = result.document
                                        validateDocument(doc).forEach { problems += "$where: invalid: $it" }
                                        val ctx = RenderContext(tokens, font.fonts, brand.images, Locale.forLanguageTag(locale))

                                        for (layer in doc.layers)
                                            when (layer) {
                                                is Layer.Text -> measureLayer(layer, ctx).text!!.let {
                                                    if (it.overflow)
                                                        problems += "$where: text ${layer.id} overflows its box"

                                                    if (it.missingGlyphs)
                                                        problems += "$where: text ${layer.id} has glyphs the font cannot draw"
                                                }
                                                is Layer.Cta -> measureLayer(layer, ctx).text!!.let {
                                                    if (it.overflow)
                                                        problems += "$where: the button label does not fit its button"
                                                }
                                                else -> {}
                                            }

                                        if (copy.name in overlapCases)
                                            overlapProblems(doc, ctx, format).forEach { problems += "$where: overlap: $it" }

                                        doc.origin!!.let { origin ->
                                            origin.dropped.forEach { dropped.add("$where: ${it.slot} (${it.reason})") }
                                            origin.squeezed.forEach { squeezed.add("$where: ${it.slot} (squeezed to ${"%.1f".format(it.size)} px, below the ${"%.1f".format(it.minimum)} px minimum of this layout)") }
                                        }
                                    }
                                }
                            }
                    }

    return GuaranteeRun(built, attempts, failures, notGuaranteed, problems, squeezed, dropped)
}
