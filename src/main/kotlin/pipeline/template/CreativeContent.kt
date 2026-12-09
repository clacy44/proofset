package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import kotlinx.serialization.Serializable

/** The words and the hero reference one creative is built from. */
@Serializable
data class CreativeContent(
    val productId: String,
    val locale: String,
    val headline: String, // required
    val eyebrow: String? = null,
    val subheadline: String? = null,
    val cta: String? = null,
    val legal: String? = null,
    val badge: List<String> = emptyList(),
    val legalRequired: Boolean = false, // true: dropping the legal line fails the format
    val hero: String? = null, // asset reference for the hero slot; null = no hero yet
    val product: ProductCut? = null, // the product alone, when the creative shows product and backdrop as two layers
    val backdrop: String? = null // asset reference of the backdrop picture behind the product
)

/** Text content only; the caller sets [CreativeContent.hero] after choosing the hero shape for the format (C.9). */
fun interface ContentSource {
    fun content(product: Product, locale: String, message: LocalizedMessage): CreativeContent
}

/**
 * The command line's content: eyebrow = the product's name, headline = the localized message, and the call to action
 * and legal line from the brand's adCopy for the locale. A locale with no adCopy entry gets neither (the caller warns
 * once per locale).
 */
fun defaultContentSource(brand: Brand): ContentSource = ContentSource { product, locale, message ->
    val copy = brand.adCopy[locale]

    CreativeContent(
        productId = product.id,
        locale = locale,
        headline = message.text,
        eyebrow = product.name,
        cta = copy?.cta?.takeIf { it.isNotBlank() },
        legal = copy?.legal?.takeIf { it.isNotBlank() }
    )
}

/** The hero window's width / height for this template and format, or null when the class has no hero. Pure geometry. */
fun heroWindowAspect(template: Template, format: Format): Double? {
    // A plan's template draws a format with a safe area of its own at its virtual frame (StoryFrame.kt).
    val built = if (template.virtualFrame) layoutFormatOf(format) else format
    val spec = template.layouts[aspectClassOf(built.width, built.height)]?.hero ?: return null
    val box = frameOf(built).box(spec.box)

    return if (box.width > 0.0 && box.height > 0.0) box.width / box.height else null
}
