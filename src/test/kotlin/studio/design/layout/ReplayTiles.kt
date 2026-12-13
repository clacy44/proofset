package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import kotlin.math.hypot
import kotlin.math.max
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.min
import kotlin.math.sqrt

/** The environment variable that names the sizes drawn large for each saved design of a replay, comma separated; none are drawn without it. */
private const val TILE_SIZES_VARIABLE = "REPLAY_TILE_SIZES"

/** The most pixels a picture of the studio may have, less a margin. */
private const val MAX_PIXELS = 15_000_000.0

/**
 * The sizes named by [TILE_SIZES_VARIABLE] of the saved design [layoutId], for the first product of [campaign], drawn at four times their size (less where the picture would pass what the
 * studio draws) into [out] as [stem]-[size].png.
 */
internal suspend fun sizeTiles(app: StudioApp, campaign: Campaign, layoutId: String, stem: String, out: Path, text: StringBuilder) {
    val wanted = System.getenv(TILE_SIZES_VARIABLE).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val product = campaign.brief.products.firstOrNull() ?: return

    for (format in builtInFormats().filter { it.id in wanted && it.id in campaign.formatIds }) {
        val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
        val layers = (app.documentBuilder.freshDocument(campaign, key, layoutId, allowCandidate = true) as? BuildResult.Built)?.document?.layers.orEmpty()
        text.appendLine("  ${format.id} of product 1: images ${imageLayersLine(layers)}")

        val scale = min(4.0, sqrt(MAX_PIXELS / (format.width * format.height)))

        Files.write(out.resolve("$stem-${format.id}.png"), app.renderService.preview(campaign.id, key, layoutId, scale))
    }
}

/** The distance between two boxes, 0 where they touch or overlap. */
private fun distance(a: Box, b: Box): Double {
    val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
    val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

    return hypot(dx, dy)
}

/**
 * One line for each of the smallest sizes (under 120 px high or under 330 px wide) of the saved design [layoutId], for the first product of [campaign]: the legal line (its size, or why it is not there), the eyebrow, the distance from the lowest
 * ink of the words and the button to the frame's foot, and the distance between the logo's box and the button's. Written to [text]; a measure for a reader of the replay's report, which asserts nothing.
 */
internal suspend fun smallSizeRows(app: StudioApp, campaign: Campaign, layoutId: String, stem: String, text: StringBuilder) {
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val product = campaign.brief.products.firstOrNull() ?: return
    val context = app.renderContexts.forBrand(campaign.brandId).context(locale)

    for (format in builtInFormats().filter { it.id in campaign.formatIds }) {
        val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
        val built = app.documentBuilder.freshDocument(campaign, key, layoutId, allowCandidate = true) as? BuildResult.Built ?: continue
        val document = built.document
        val layers = document.layers
        val dropped = document.origin?.dropped.orEmpty()

        fun sizeOf(slot: String): String {
            val layer = layers.firstOrNull { it.slot == slot } as? Layer.Text
                ?: return "none (" + (dropped.firstOrNull { it.slot == slot }?.reason ?: "no layer, no sentence") + ")"

            return "%.1f px".format(measureLayer(layer, context).text?.fontSize ?: layer.fontSize)
        }

        text.appendLine("  LEGAL $stem ${format.id} ${format.width}x${format.height}: ${sizeOf("legal")}")

        if (!(format.height < 120 || format.width < 330) || format.safeArea != null)
            continue

        val words = layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot in setOf("eyebrow", "headline", "subheadline", "cta", "legal") }
        val foot = words.maxOfOrNull { measureLayer(it, context).bounds.let { b -> b.y + b.height } }?.let { format.height - it }
        val logo = layers.firstOrNull { it is Layer.Logo }
        val button = layers.firstOrNull { it is Layer.Cta }
        val gap = if (logo != null && button != null) distance(layerBox(logo), measureLayer(button, context).bounds) else null

        text.appendLine("  SMALL $stem ${format.id} ${format.width}x${format.height}: legal ${sizeOf("legal")}; eyebrow ${sizeOf("eyebrow")}; ink to foot ${foot?.let { "%.1f".format(it) }}; logo to button ${gap?.let { "%.1f".format(it) }}; template ${document.origin?.templateId}")
    }
}
