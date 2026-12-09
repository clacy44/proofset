package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * logo_present expects the logo over the ground it is drawn on, not alone: a plate or panel that contrasts with the
 * logo blends into its soft edges, and that is not a change to the logo.
 */
class LogoPresentGroundTest {
    private data class Case(
        val brandId: String,
        val templateId: String,
        val formatId: String
    )

    private val cases = listOf(
        Case("maison-orvane", "fullbleed", "social-landscape"),
        Case("strideon", "diagonal", "mobile-banner")
    )

    private fun documentOf(case: Case): Pair<CreativeDocument, RenderContext> {
        val brand = galleryBrands.first { it.id == case.brandId }
        val locale = brand.locales.first()
        val template = builtInTemplates().first { it.id == case.templateId }
        val format = builtInFormats().first { it.id == case.formatId }
        val built = buildDocument(
            template,
            format,
            brand.content(brand.productIds.first(), locale),
            brand.tokens,
            exampleFonts
        )
        return (built as Built).document to brand.context(locale)
    }

    private fun logoPresent(document: CreativeDocument, renderContext: RenderContext, brandId: String): CheckOutcome {
        val brand = galleryBrands.first { it.id == brandId }
        val copy = document.layers.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }.map { it.id }.toSet()
        val outcomes = reviewCreative(
            document,
            renderDocument(document, renderContext, 1.0),
            renderDocument(document, renderContext, 1.0, copy),
            renderContext,
            brand.kit,
            CreativeFacts()
        )
        return outcomes.single { it.check == "logo_present" }
    }

    private fun flipped(source: BufferedImage): BufferedImage {
        val out = BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until source.height) for (x in 0 until source.width) out.setRGB(
            source.width - 1 - x,
            y,
            source.getRGB(x, y)
        )
        return out
    }

    @Test
    fun `the logo passes on the page and on its plate`() {
        for (case in cases) {
            val (doc, ctx) = documentOf(case)
            val outcome = logoPresent(doc, ctx, case.brandId)
            assertEquals(Status.PASS, outcome.status, "$case: ${outcome.message}")
        }
        val (strideon, _) = documentOf(cases[1])
        assertTrue(
            strideon.layers.any { it.id == "logo-plate" },
            "the strideon banner is a plated logo, which is what this case is for"
        )
    }

    @Test
    fun `a flipped logo in the picture is still blocked`() {
        val case = cases[1]
        val brand = galleryBrands.first { it.id == case.brandId }
        val (doc, ctx) = documentOf(case)
        val flippedLogo = flipped(brand.kit.logo)
        val images = ImageSource { ref -> if (ref == "logo/primary") flippedLogo else brand.images.image(ref) }
        val outcome = logoPresent(
            doc,
            RenderContext(ctx.tokens, ctx.fonts, images, Locale.forLanguageTag(brand.locales.first())),
            case.brandId
        )
        assertEquals(Status.BLOCKING, outcome.status, outcome.message)
    }
}
