package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol

/** A document built from an example brand's own template and copy, with the context it renders in. */
internal class BuiltCreative(
    val document: CreativeDocument,
    val renderContext: RenderContext,
    val brand: ExampleBrand
)

internal fun builtCreative(
    brand: ExampleBrand = migasol,
    formatId: String = "social-square",
    locale: String = "en",
    product: Int = 0,
    templateId: String = brand.kit.brand.template,
    withBadge: Boolean = true
): BuiltCreative {
    val format = builtInFormats().single { it.id == formatId }
    val content = brand.content(brand.products[product], locale).let { if (withBadge) it else it.copy(badge = emptyList()) }
    val built = buildDocument(builtInTemplate(templateId)!!, format, content, brand.tokens, exampleFonts)
    return BuiltCreative((built as Built).document, brand.context(locale), brand)
}

/** The ad as it ships and the same ad with every copy layer hidden, which is the pair the review takes. */
internal fun renderPair(document: CreativeDocument, renderContext: RenderContext): Pair<RenderedDocument, RenderedDocument> {
    val copy = document.layers.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }.map { it.id }.toSet()
    return renderDocument(document, renderContext, 1.0) to renderDocument(document, renderContext, 1.0, copy)
}

internal fun review(
    document: CreativeDocument,
    renderContext: RenderContext,
    kit: BrandKit,
    facts: CreativeFacts = CreativeFacts()
): List<CheckOutcome> {
    val (rendered, background) = renderPair(document, renderContext)
    return reviewCreative(document, rendered, background, renderContext, kit, facts)
}

internal fun List<CheckOutcome>.of(check: String) = filter { it.check == check }
