package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.store.DocKey
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The wide sizes and the strips whose columns and bare ground a replay prints, in the order they are printed. */
private val bannerSizes = listOf("billboard", "email-banner", "web-hero", "large-mobile-banner", "leaderboard", "large-leaderboard")

/** A shape of at least this share of the tile's area, and every wash, is ground (a field, a stripe, a tone on tone band), not a thing that stands on it. */
private const val GROUND_SHARE = 0.4

/** The part of a banner a layer belongs to: the four columns of the layout, and what is not a column. */
private enum class Part(val label: String) {
    LOGO("logo"),
    WORDS("words"),
    BUTTON("button"),
    PHOTOGRAPH("photograph"),
    OTHER("other")
}

private fun partOf(layer: Layer): Part = when {
    layer is Layer.Logo || layer.slot?.startsWith("logo") == true -> Part.LOGO
    layer is Layer.Text -> Part.WORDS
    layer is Layer.Cta -> Part.BUTTON
    layer is Layer.Image -> Part.PHOTOGRAPH
    else -> Part.OTHER
}

/** What [layer] draws as a box in tile pixels: the renderer's own bounds (the ink of a text), turned about the layer's center when it is turned. */
private fun drawnBox(layer: Layer, metrics: LayerMetrics?): GroundBox {
    val box = metrics?.bounds ?: return GroundBox(layer.x, layer.y, layer.width, layer.height)

    if (layer.rotation == 0.0)
        return GroundBox(box.x, box.y, box.width, box.height)

    val centerX = layer.x + layer.width / 2
    val centerY = layer.y + layer.height / 2
    val angle = Math.toRadians(layer.rotation)
    val corners = listOf(box.x to box.y, box.x + box.width to box.y, box.x to box.y + box.height, box.x + box.width to box.y + box.height)
    val turned = corners.map { (x, y) ->
        val dx = x - centerX
        val dy = y - centerY

        (centerX + dx * cos(angle) - dy * sin(angle)) to (centerY + dx * sin(angle) + dy * cos(angle))
    }
    val left = turned.minOf { it.first }
    val top = turned.minOf { it.second }

    return GroundBox(left, top, turned.maxOf { it.first } - left, turned.maxOf { it.second } - top)
}

private fun union(boxes: List<GroundBox>): GroundBox? {
    if (boxes.isEmpty())
        return null

    val left = boxes.minOf { it.x }
    val top = boxes.minOf { it.y }

    return GroundBox(left, top, boxes.maxOf { it.right } - left, boxes.maxOf { it.bottom } - top)
}

private fun percent(part: Double, whole: Double): String = "%.0f%%".format(100 * part / whole)

/** One column of a banner: the box of everything of one part, and how much of the column's full-height strip no layer reaches. */
private fun columnLine(part: Part, held: List<GroundBox>, height: Double, width: Double, all: List<GroundBox>): String {
    val box = union(held) ?: return "  ${part.label}: none"
    val inside = all.mapNotNull { cover ->
        val left = max(cover.x, box.x)
        val right = min(cover.right, box.right)

        if (right > left) GroundBox(left - box.x, cover.y, right - left, cover.height) else null
    }
    val strip = box.width * height
    val empty = strip - coveredArea(box.width, height, inside)

    return "  %s: x %.0f to %.0f (%.0f px, %s of the width), y %.0f to %.0f; its column is %s empty".format(
        part.label, box.x, box.right, box.width, percent(box.width, width), box.y, box.bottom, percent(empty, strip)
    )
}

/** The part whose column the empty rectangle [empty] lies over most, or the gap it lies in. */
private fun wasteOf(empty: GroundBox, columns: Map<Part, GroundBox>): String {
    val overlaps = columns.mapValues { (_, box) -> max(0.0, min(empty.right, box.right) - max(empty.x, box.x)) }
    val most = overlaps.maxByOrNull { it.value }

    return if (most == null || most.value <= 0.0) "no column (a gap between columns)" else "the ${most.key.label} column"
}

/** The layers of [document] that stand on its ground, each with the box it draws: every shown layer but a shape that is the ground itself (a field, a stripe, a wash). */
private fun standingOn(document: CreativeDocument, metrics: Map<String, LayerMetrics>): Map<Layer, GroundBox> {
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val shown = document.layers.filter { it.visible && it.opacity > 0.0 && it !is Layer.Group }
    val boxes = shown.associateWith { drawnBox(it, metrics[it.id]) }

    return boxes.filter { (layer, box) -> !(layer is Layer.Shape && (box.area >= GROUND_SHARE * width * height || layer.slot?.startsWith("wash") == true)) }
}

/** The largest rectangle of a tile that meets no layer but the ground: its [box], its [share] of the tile and the [part] whose column it lies over most ("the gap between columns" when none). */
internal class EmptyRectangle(
    val box: GroundBox,
    val share: Double,
    val part: String
)

/** The largest rectangle of the tile of [document] that meets no layer but the ground, and what it lies over. */
internal fun emptyRectangleOf(document: CreativeDocument, metrics: Map<String, LayerMetrics>): EmptyRectangle {
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val things = standingOn(document, metrics)
    val empty = largestEmptyRectangle(width, height, things.values.toList())
    val byPart = things.entries.groupBy({ partOf(it.key) }, { it.value })
    val columns = byPart.filterKeys { it != Part.OTHER }.mapNotNull { (part, held) -> union(held)?.let { part to it } }.toMap()

    return EmptyRectangle(empty, empty.area / (width * height), wasteOf(empty, columns))
}

/** The share of the tile of [document] that its largest rectangle meeting no layer but the ground takes. */
internal fun emptyShareOf(document: CreativeDocument, metrics: Map<String, LayerMetrics>): Double = emptyRectangleOf(document, metrics).share

/** The tile of [document] as text: its columns, its bare ground and the largest rectangle that meets no layer but the ground. */
private fun tileLines(size: String, document: CreativeDocument, metrics: Map<String, LayerMetrics>): List<String> {
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val things = standingOn(document, metrics)
    val covers = things.values.toList()
    val empty = largestEmptyRectangle(width, height, covers)
    val byPart = things.entries.groupBy({ partOf(it.key) }, { it.value })
    val columns = byPart.filterKeys { it != Part.OTHER }.mapNotNull { (part, held) -> union(held)?.let { part to it } }.toMap()
    val bare = percent(width * height - coveredArea(width, height, covers), width * height)
    val lines = mutableListOf("$size ${width.toInt()}x${height.toInt()}: bare ground $bare")

    lines += "  largest empty rectangle: x %.0f to %.0f, y %.0f to %.0f, %s of the tile; the waste is %s".format(
        empty.x, empty.right, empty.y, empty.bottom, percent(empty.area, width * height), wasteOf(empty, columns)
    )

    for (part in Part.entries.filter { it != Part.OTHER })
        lines += columnLine(part, byPart[part].orEmpty(), height, width, covers)

    for ((layer, box) in things)
        lines += "    %s %s %s: x %.0f to %.0f, y %.0f to %.0f".format(partOf(layer).label, layer::class.simpleName, layer.slot ?: layer.id, box.x, box.right, box.y, box.bottom)

    return lines
}

/**
 * For the saved design [layoutId] of [campaign] and its first product, the columns and the bare ground of the wide sizes and the strips,
 * appended to [text] under [stem]: each part's box and how much of its column no layer reaches, and the largest rectangle that meets no layer
 * but the ground, with the column it lies over.
 */
internal suspend fun bannerTable(app: StudioApp, campaign: Campaign, layoutId: String, stem: String, text: StringBuilder) {
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val product = campaign.brief.products.firstOrNull() ?: return
    val context = app.renderContexts.forBrand(campaign.brandId).context(locale)

    text.appendLine("  banner table of $stem")

    for (format in builtInFormats().filter { it.id in bannerSizes && it.id in campaign.formatIds }.sortedBy { bannerSizes.indexOf(it.id) }) {
        val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
        val built = app.documentBuilder.freshDocument(campaign, key, layoutId, allowCandidate = true) as? BuildResult.Built

        if (built == null) {
            text.appendLine("  ${format.id}: not built")
            continue
        }

        val document = normalize(built.document, context)
        tileLines(format.id, document, renderDocument(document, context).metrics).forEach { text.appendLine("  $it") }
    }
}
