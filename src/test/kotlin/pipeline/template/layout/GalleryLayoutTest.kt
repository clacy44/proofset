package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.reviewCreative
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.GalleryBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private val defaultFormats = builtInFormats().filter { it.inDefaultSet }

/** A spacing problem that names the logo layer, whose id is "logo". */
private val logoPiece = Regex("""\blogo\b""")

/**
 * The eight gallery brands (GalleryBrands.kt) have wide wordmark logos that vanish on a primary panel. Every standard
 * design at every default size must lay out for every one of them with stand-in pictures, in both of its languages, and
 * no logo may be refused or unreadable.
 */
@Tag("slow")
class GalleryLayoutTest {
    /**
     * Every gallery build at the copy [copyOf] makes: how many were built, the refusals as sentences, and the spacing
     * problems of the ones built that name the logo.
     */
    private class Sweep(
        val built: Int,
        val refused: List<String>,
        val overlaps: List<String>
    )

    private fun sweep(copyOf: (CreativeContent) -> CreativeContent): Sweep {
        val refused = mutableListOf<String>()
        val overlaps = mutableListOf<String>()
        var built = 0

        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats)
                    for (locale in brand.locales)
                        for (product in brand.productIds) {
                            val name = "${brand.id} ${template.id} ${format.id} $locale $product"

                            when (val result = buildDocument(template, format, copyOf(brand.content(product, locale)), brand.tokens, exampleFonts)) {
                                is BuildResult.Built -> {
                                    built++
                                    // Only the logo's spacing is asserted here; GalleryEveryBuildTest asserts every pair of copy.
                                    overlapProblems(result.document, brand.context(locale), format)
                                        .filter { logoPiece.containsMatchIn(it) }
                                        .forEach { overlaps += "$name: $it" }
                                }
                                is BuildResult.Failed -> refused += "$name: ${result.failure.slot}: ${result.failure.reason}"
                            }
                        }

        return Sweep(built, refused, overlaps)
    }

    @Test
    fun `every standard design lays out at every default size for every gallery brand, and no logo is refused`() {
        val result = sweep { it }
        assertEquals(emptyList<String>(), result.refused.filter { ": logo: " in it }, "logo refusals")
        assertEquals(emptyList<String>(), result.refused, "refusals of any kind")
        assertEquals(emptyList<String>(), result.overlaps, "pieces of copy closer than the spacing rules allow, a widened logo included")
        assertEquals(8 * builtInTemplateIds.size * 15 * 2 * 2, result.built)
    }

    @Test
    fun `at the limits of the copy no logo is refused and the copy keeps its distance from the logo`() {
        val result = sweep { limitCopy(it) }
        assertEquals(emptyList<String>(), result.refused.filter { ": logo: " in it }, "logo refusals at limit copy")
        assertEquals(emptyList<String>(), result.overlaps, "pieces of copy closer than the spacing rules allow at limit copy")
        assertEquals(emptyList<String>(), result.refused, "refusals at limit copy")
        assertEquals(8 * builtInTemplateIds.size * 15 * 2 * 2, result.built)
    }

    @Test
    fun `the logo plate never makes a creative fail the logo check that it would pass without one`() {
        val blocked = mutableListOf<String>()
        var compared = 0

        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats) {
                    val locale = brand.locales.first()
                    val content = brand.content(brand.productIds.first(), locale)
                    val bare = brand.tokens.let { BrandTokens(it.colors, it.display, it.text, it.logos, it.logoAspects, it.revision) }
                    val withInks = logoPresentBlocks(brand, template, format, content, brand.tokens)
                    val withoutInks = logoPresentBlocks(brand, template, format, content, bare)

                    if (withInks == null || withoutInks == null)
                        continue

                    compared++

                    if (withInks && !withoutInks)
                        blocked += "${brand.id} ${template.id} ${format.id}"
                }

        assertEquals(emptyList<String>(), blocked, "creatives blocked on logo_present only with the plate")
        assertEquals(8 * builtInTemplateIds.size * 15, compared)
    }

    /**
     * True when logo_present blocks the creative built with [tokens], false when it does not; null when the build is
     * refused.
     */
    private fun logoPresentBlocks(
        brand: GalleryBrand,
        template: Template,
        format: Format,
        content: CreativeContent,
        tokens: BrandTokens
    ): Boolean? {
        val doc = (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: return null
        val ctx = RenderContext(tokens, exampleFonts, brand.images, Locale.forLanguageTag(content.locale))
        val copy = doc.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }.map { it.id }.toSet()
        val outcomes = reviewCreative(
            doc,
            renderDocument(doc, ctx, 1.0),
            renderDocument(doc, ctx, 1.0, copy),
            ctx,
            brand.kit,
            CreativeFacts()
        )
        return outcomes.any { it.check == "logo_present" && it.status == Status.BLOCKING }
    }

    @Test
    fun `no logo of a gallery brand is unreadable on any standard design at any default size`() {
        val unreadable = mutableListOf<String>()
        var checked = 0
        var plated = 0

        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats) {
                    val locale = brand.locales.first()
                    val doc = (buildDocument(template, format, brand.content(brand.productIds.first(), locale), brand.tokens, exampleFonts) as BuildResult.Built).document
                    val ctx = brand.context(locale)
                    val copy = doc.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }.map { it.id }.toSet()
                    val outcomes = reviewCreative(
                        doc,
                        renderDocument(doc, ctx, 1.0),
                        renderDocument(doc, ctx, 1.0, copy),
                        ctx,
                        brand.kit,
                        CreativeFacts()
                    )
                        .filter { it.check == "logo_readable" && it.status != Status.NOT_CHECKED }

                    if (outcomes.isNotEmpty())
                        checked++

                    if (doc.layers.any { it.id == "logo-plate" })
                        plated++

                    outcomes.filter { it.status != Status.PASS }.forEach { unreadable += "${brand.id} ${template.id} ${format.id}: ${it.status} ${it.message}" }
                }

        assertEquals(emptyList<String>(), unreadable)
        // The check measures the logos on a flat ground; the others lie on the picture, which no check here can see.
        assertTrue(checked > 250, "creatives whose logo was measured: $checked of ${8 * builtInTemplateIds.size * 15}")
        assertTrue(plated > 100, "creatives that got a plate: $plated")
    }
}
