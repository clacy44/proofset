package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutSetupOf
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
    val backdrop: String? = null, // asset reference of the backdrop picture behind the product
    val heroSubject: HeroSubject? = null // where the product is in the hero photograph; read only when there is no product cut
)

/** Text content only; the caller sets [CreativeContent.hero] after choosing the hero shape for the format. */
fun interface ContentSource {
    fun content(product: Product, locale: String, message: LocalizedMessage): CreativeContent
}

/**
 * The default content, used when a run's configuration names no other source: eyebrow = the product's name, headline = the localized message, and the call to action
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
    // The layout the engine draws at the size, and the frame it draws it in (LayoutSetup.kt).
    val setup = layoutSetupOf(template, format)
    val built = setup.format
    val spec = setup.template.layouts[aspectClassOf(built.width, built.height)]?.hero ?: return null
    val box = frameOf(built).box(spec.box)

    return if (box.width > 0.0 && box.height > 0.0) box.width / box.height else null
}
