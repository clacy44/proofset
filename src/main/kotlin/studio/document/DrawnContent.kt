package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.production.ProductOnBackdrop
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.withSplit
import io.github.clacy44.creative.studio.render.BrandRender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The words and pictures the creative of [product] in [locale] is drawn from: the campaign's words in that language ([message] is its
 * message), the photograph it shows and where its product stands in it ([heroSubjects] says), and its [split] (the product alone and its
 * backdrop) when it is shown that way. Every build of a creative takes its content from here, so that what is read of a build is what the
 * studio draws. A product with no photograph chosen shows [shown], when there is one, and else the backdrop of its split; [shown] is the
 * designer's photograph, which stands for the product's own picture where that does not exist yet.
 */
internal suspend fun drawnContent(
    campaign: Campaign,
    product: Product,
    locale: String,
    message: LocalizedMessage,
    brand: BrandRender,
    heroSubjects: HeroSubjects,
    split: ProductOnBackdrop?,
    shown: String? = null
): CreativeContent {
    val written = campaignContent(
        campaign = campaign,
        product = product,
        locale = locale,
        message = message,
        brandCopy = brand.kit.brand.adCopy
    )
    // A product shown as a product and a backdrop needs no photograph; its backdrop stands in the hero's place, as
    // it does in a production run.
    val hero = campaign.media[product.id]?.heroAssetId ?: shown ?: split?.backdropId
    // The layout fits a single photograph to where its product is, as the proof measured it; a product shown as a
    // product and a backdrop is placed by the layout and needs no subject.
    val subject = if (split == null) withContext(Dispatchers.IO) { heroSubjects.of(brand.images, hero) } else null

    return written.copy(hero = hero, heroSubject = subject).withSplit(split)
}
