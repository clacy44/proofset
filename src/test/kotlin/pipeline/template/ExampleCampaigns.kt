package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.reviewCreative
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Locale

/**
 * The words a campaign of an example folder is made with: what the command line makes of the brief, or what the studio
 * seeds.
 */
internal enum class CopyVariant { BRIEF, STUDIO }

/** The brief of the example folder of [brand], as the command line reads it. */
internal fun briefOf(brand: ExampleBrand): Brief = loadBrief(Path.of("examples/${brand.id}/brief.json"))

/**
 * The locales a campaign of this brief is made in: English, then the market's language when the brief translates the
 * message.
 */
internal fun localesOf(brand: ExampleBrand): List<String> = localizedMessages(briefOf(brand)).keys.toList()

/**
 * The studio's seeded campaigns (studio store/Seed.kt: MigaSol "Golden Mornings" on arch, Larkwell "Summer Refresh" on
 * diagonal) as words: the eyebrow, subheadline, badge and, for MigaSol, the message are the seed's own. The button and
 * the legal line are the brand's adCopy, as in the seed. A change to the seed's words is a change here.
 */
private fun studioContent(brand: ExampleBrand, product: Product, locale: String, message: String): CreativeContent {
    val spanish = locale != "en"
    val adCopy = checkNotNull(brand.kit.brand.adCopy[locale])
    return if (brand.id == "larkwell") {
        CreativeContent(
            productId = product.id, locale = locale, headline = message,
            eyebrow = if (spanish) "Verano Larkwell" else "Summer refresh",
            subheadline = if (spanish) "Pequeños gustos para los largos días de verano." else "Small treats for long summer days.",
            cta = adCopy.cta, legal = adCopy.legal
        )
    } else {
        CreativeContent(
            productId = product.id, locale = locale, headline = if (spanish) "Dale un toque dorado a tus mañanas" else "Make mornings golden",
            eyebrow = if (spanish) "Nuevo en México" else "New in Mexico",
            subheadline = if (spanish) "Tus favoritos del desayuno, listos en minutos." else "Breakfast favorites, ready in minutes.",
            cta = adCopy.cta, legal = adCopy.legal, badge = listOf(if (spanish) "Nuevo" else "New")
        )
    }
}

/**
 * The content of one creative of the example campaign of [brand], with the hero reference the contact sheets and tests
 * use.
 */
internal fun campaignContent(
    brand: ExampleBrand,
    variant: CopyVariant,
    product: Product,
    locale: String
): CreativeContent {
    val message = localizedMessages(briefOf(brand)).getValue(locale)
    val content = when (variant) {
        CopyVariant.BRIEF -> defaultContentSource(brand.kit.brand).content(product, locale, message)
        CopyVariant.STUDIO -> studioContent(brand, product, locale, message.text)
    }
    return content.copy(hero = "hero/${product.id}")
}

/** One creative of a campaign as the pipeline makes it: laid out, drawn with and without its copy, and reviewed. */
internal class ReviewedCreative(
    val document: CreativeDocument,
    val context: RenderContext,
    val outcomes: List<CheckOutcome>
)

/** A picture of one flat [color], for every hero reference and nothing else. */
internal fun flatHeroes(brand: ExampleBrand, color: Color): ImageSource {
    val flat = BufferedImage(1200, 1200, BufferedImage.TYPE_INT_ARGB)
    val g = flat.createGraphics()
    g.color = color
    g.fillRect(0, 0, flat.width, flat.height)
    g.dispose()
    return ImageSource { ref -> if (ref.startsWith("hero/")) flat else brand.images.image(ref) }
}

/**
 * The document and review of one creative, exactly as the pipeline's makeCreative does it (Pipeline.kt): built under
 * the brand's tokens, drawn at 1.0, drawn again with the copy hidden, reviewed. [images] replaces the brand's pictures
 * when a test needs others.
 */
internal fun reviewedCreative(
    template: Template,
    format: Format,
    brand: ExampleBrand,
    content: CreativeContent,
    images: ImageSource = brand.images
): ReviewedCreative? {
    val built = buildDocument(template, format, content, brand.tokens, exampleFonts) as? Built ?: return null
    val doc = built.document
    val ctx = RenderContext(brand.tokens, exampleFonts, images, Locale.forLanguageTag(content.locale))
    val rendered = renderDocument(doc, ctx, 1.0)
    val copy = doc.layers.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }.map { it.id }.toSet()
    val background = renderDocument(doc, ctx, 1.0, copy)
    return ReviewedCreative(
        doc,
        ctx,
        reviewCreative(
            doc,
            rendered,
            background,
            ctx,
            brand.kit,
            CreativeFacts()
        )
    )
}
