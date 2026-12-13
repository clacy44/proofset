package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.productBoxes
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.splitPictures
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The picture layers of [layers] (the backdrop, the product, a single hero): id, box, fit, crop and asset, one after the other. */
internal fun imageLayersLine(layers: List<Layer>): String = layers.filterIsInstance<Layer.Image>().joinToString(" | ") {
    "${it.id} x ${"%.1f".format(it.x)} y ${"%.1f".format(it.y)} w ${"%.1f".format(it.width)} h ${"%.1f".format(it.height)} foot ${"%.1f".format(it.y + it.height)} ${it.fit} focus ${it.crop.focusX}, ${it.crop.focusY} zoom ${it.crop.zoom} asset ${it.asset}"
}

/** The distance between two boxes, 0 where they touch or overlap. */
private fun gapOf(a: Box, b: Box): Double =
    hypot(max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width))), max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height))))

/** How far a product may run into a band, in px, before the report tells it in a line of its own. */
private const val PRODUCT_UNDER_BAND_PX = 0.5

/** The content of the product [productId] of [campaign] with what the picture rules read of its photograph: where its product stands, as the studio's build locates it. */
private suspend fun located(app: StudioApp, campaign: Campaign, productId: String, locale: String): CreativeContent {
    val split = app.assets.splitPictures(campaign, productId)
    val hero = campaign.media[productId]?.heroAssetId ?: split?.backdropId
    val subject = if (split == null) app.heroSubjects.of(app.renderContexts.forBrand(campaign.brandId).images, hero) else null

    return CreativeContent(productId = productId, locale = locale, headline = "", heroSubject = subject)
}

/** The most pixels a picture of the studio may have, less a margin; a story is drawn at the scale that reaches it (2.7 at 1080 by 1920), not at four times. */
private const val MAX_PIXELS = 15_000_000.0

/**
 * The story of the saved design [layoutId] for each of the first two products of [campaign], drawn large into [out] as [stem]-story-product-N.png, and in [text] the box of the
 * logo, of its plate and of the badge, the two band lines of the frame (the head band ends, the foot band begins), how far the plate and the badge run
 * into a band, and the box of the located product (top and bottom) with how far it runs into a band, 0.0 when it stands whole between them; a product
 * that runs more than [PRODUCT_UNDER_BAND_PX] into a band is told in a line of its own, "PRODUCT UNDER A BAND".
 */
internal suspend fun storyTiles(app: StudioApp, campaign: Campaign, layoutId: String, stem: String, out: Path, text: StringBuilder) {
    val story = builtInFormats().firstOrNull { it.id == "story" && it.id in campaign.formatIds } ?: return
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val head = safeAreaOf(story).top
    val foot = story.height - safeAreaOf(story).bottom

    for ((index, product) in campaign.brief.products.take(2).withIndex()) {
        val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, story.id, locale))
        val document = (app.documentBuilder.freshDocument(campaign, key, layoutId, allowCandidate = true) as? BuildResult.Built)?.document
        val layers = document?.layers.orEmpty()
        val logo = layers.firstOrNull { it is Layer.Logo }
        val plate = layers.firstOrNull { it.slot == "logo-plate" } ?: logo
        val badge = layers.firstOrNull { it is Layer.Badge }
        val hero = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" }
        val subject = campaign.media[product.id]?.heroAssetId?.let { app.heroSubjects.of(app.renderContexts.forBrand(campaign.brandId).images, it) }
        val productBox = if (hero != null && subject != null) subjectBox(subject, Box(hero.x, hero.y, hero.width, hero.height), hero.crop) else null
        val away = if (plate != null && productBox != null) gapOf(layerBox(plate), productBox) else null
        val overrun = listOfNotNull(plate, badge).maxOfOrNull { max(0.0, head - it.y) + max(0.0, it.y + it.height - foot) } ?: 0.0
        val box = { layer: Layer? -> layer?.let { "%.0f to %.0f".format(it.y, it.y + it.height) } ?: "-" }
        val products = document?.let { productBoxes(it, located(app, campaign, product.id, locale)) }.orEmpty()
        val productTop = products.minOfOrNull { it.y }
        val productFoot = products.maxOfOrNull { it.y + it.height }
        val productSpan = if (productTop == null || productFoot == null) "-" else "%.0f to %.0f".format(productTop, productFoot)
        val productUnder = products.maxOfOrNull { max(0.0, head - it.y) + max(0.0, it.y + it.height - foot) } ?: 0.0
        text.appendLine("  story of product ${index + 1}: logo y ${box(logo)}, plate y ${box(plate)}, badge y ${box(badge)}; the head band ends at y $head and the foot band begins at y $foot; images ${imageLayersLine(layers)}; the plate and the badge run ${"%.1f".format(overrun)} px into a band; the product stands at y $productSpan and runs ${"%.1f".format(productUnder)} px into a band; plate box ${plate?.let { layerBox(it) }}; located product box $productBox; the plate stands ${away?.let { "%.1f".format(it) }} px from the located product")

        if (productUnder > PRODUCT_UNDER_BAND_PX)
            text.appendLine("PRODUCT UNDER A BAND: $stem product ${index + 1}: ${"%.1f".format(productUnder)} px")

        val scale = min(4.0, sqrt(MAX_PIXELS / (story.width * story.height)))
        Files.write(out.resolve("$stem-story-product-${index + 1}.png"), app.renderService.preview(campaign.id, key, layoutId, scale))
    }
}
