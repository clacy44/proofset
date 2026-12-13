package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.document.store.DocKey
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** The scale a sheet's tiles are drawn at before the sheet scales the large ones down. */
private const val SHEET_SCALE = 1.0

/**
 * The sheet of one saved design: the campaign's own brand, copy and photograph at every size of the campaign, as the studio
 * draws them (its preview of [layoutId]), for the [productNumber]th product of the campaign. A size that cannot be drawn is a red tile with the sentence that says why.
 */
internal suspend fun replaySheet(app: StudioApp, campaignId: String, layoutId: String, title: String, productNumber: Int = 1): BufferedImage {
    val campaign = app.campaigns.require(campaignId)
    val product = campaign.brief.products[productNumber - 1].id
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val formats = builtInFormats().filter { it.id in campaign.formatIds }
    val tiles = formats.map { format ->
        val key = app.docKeys.canonicalKey(campaignId, DocKey(product, format.id, locale))

        try {
            val png = app.renderService.preview(campaignId, key, layoutId, SHEET_SCALE)

            SheetTile(format, ImageIO.read(ByteArrayInputStream(png)), "")
        } catch (e: RuntimeException) {
            SheetTile(format, null, e.message.orEmpty())
        }
    }

    return contactSheet(listOf(SheetSection(title, tiles)))
}
