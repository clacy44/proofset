package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.EdgeSide
import io.github.clacy44.creative.pipeline.template.layout.seam.SeamLine
import io.github.clacy44.creative.pipeline.template.layout.seam.leftOut
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLines
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.product.crossingSteps
import io.github.clacy44.creative.pipeline.template.product.insideGap
import io.github.clacy44.creative.pipeline.template.product.productSeamLines
import kotlin.math.max
import kotlin.math.min

/** The overhang the words make room for, as a share of the product's extent across the seam's edge (its width for a left or right seam, its height for a top or bottom one). */
internal const val BREAKOUT_ROOM_SHARE = 0.20

/** The least share of its first-build size each text and button label keeps in the build that gives the product room. */
internal const val ROOM_WORDS_KEEP = 0.90

/** The least gain in overhang, as a share of the short side, that makes the build with room worth keeping: one crossing step. */
internal const val ROOM_GAIN = 0.02

/** The px past the clearance the words column begins from the seam's edge, so that a rounding never leaves the product short of its room. */
private const val ROOM_SLACK = 1.0

/** The sentence that says the words began further from the seam; the origin carries it, as it carries the wash's note. */
internal fun roomNote(format: Format): String = "The ${aspectClassOf(format).word} begins its words further from the seam so that the product can stand across it."

/**
 * [box], a column of words, with its edge that faces a seam moved to [room] px from the window's edge, for each of [sides] where the box lies on the
 * ground side of that edge, shares extent with [window] along it and begins nearer than [room] to it. A box that straddles the edge (the seam's disc) is not
 * touched, and nor is one that would keep less than half its extent on that axis.
 */
internal fun awayFrom(box: Box, window: Box, sides: List<EdgeSide>, room: Double): Box {
    var moved = box

    for (side in sides) {
        val candidate = when (side) {
            EdgeSide.BOTTOM -> {
                val shares = min(box.x + box.width, window.x + window.width) - max(box.x, window.x) > 0
                val edge = window.y + window.height
                val begin = edge + room

                if (shares && moved.y >= edge - 1 && moved.y < begin)
                    moved.copy(y = begin, height = moved.y + moved.height - begin)
                else
                    moved
            }
            EdgeSide.TOP -> {
                val shares = min(box.x + box.width, window.x + window.width) - max(box.x, window.x) > 0
                val end = window.y - room

                if (shares && moved.y + moved.height <= window.y + 1 && moved.y + moved.height > end)
                    moved.copy(height = end - moved.y)
                else
                    moved
            }
            EdgeSide.RIGHT -> {
                val shares = min(box.y + box.height, window.y + window.height) - max(box.y, window.y) > 0
                val edge = window.x + window.width
                val begin = edge + room

                if (shares && moved.x >= edge - 1 && moved.x < begin)
                    moved.copy(x = begin, width = moved.x + moved.width - begin)
                else
                    moved
            }
            EdgeSide.LEFT -> {
                val shares = min(box.y + box.height, window.y + window.height) - max(box.y, window.y) > 0
                val end = window.x - room

                if (shares && moved.x + moved.width <= window.x + 1 && moved.x + moved.width > end)
                    moved.copy(width = end - moved.x)
                else
                    moved
            }
        }

        val across = if (side == EdgeSide.LEFT || side == EdgeSide.RIGHT) candidate.width / box.width else candidate.height / box.height

        if (across >= 0.5)
            moved = candidate
    }

    return moved
}

/** [box] as a column of words begins in this build: kept clear of the seam by [LayoutBuilder.seamRoom], when it is set. */
internal fun LayoutBuilder.awayFromSeam(box: Box): Box {
    val room = seamRoom ?: return box
    val backdrop = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" } ?: return box
    val window = Box(backdrop.x, backdrop.y, backdrop.width, backdrop.height)

    return awayFrom(box, window, productSeamLines().map { it.edge.side }, room)
}

internal fun seamLinesOf(template: Template, format: Format): List<SeamLine> {
    val layout = template.layouts[layoutClassOf(template, format)] ?: return emptyList()

    return seamLines(layout.seam, layout.hero, frameOf(format))
}

private fun CreativeDocument.boxOf(slot: String): Box? = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == slot }?.let { Box(it.x, it.y, it.width, it.height) }

/** How far the product of [document] stands across the seam's edge on [lines], in px; 0 or less when it does not. */
private fun overhangOf(document: CreativeDocument, lines: List<SeamLine>): Double {
    val window = document.boxOf("backdrop") ?: return 0.0
    val product = document.boxOf("product") ?: return 0.0

    return lines.maxOfOrNull { -insideGap(it.edge.side, product, window) } ?: 0.0
}

/** The size of each text and button label of [document], by slot. */
private fun CreativeDocument.wordSizes(): Map<String, Double> = layers.mapNotNull { layer ->
    when (layer) {
        is Layer.Text -> layer.slot?.let { it to layer.fontSize }
        is Layer.Cta -> layer.slot?.let { it to layer.fontSize }
        else -> null
    }
}.toMap()

/**
 * Whether the build that gives the product room is kept over [first]: the product stands across by at least [ROOM_GAIN] of [short] more, it is no smaller,
 * the same slots are left out (the badge included) and none is squeezed that was not, and every text and label keeps [ROOM_WORDS_KEEP] of its size.
 */
internal fun roomKept(first: CreativeDocument, second: CreativeDocument, lines: List<SeamLine>, short: Double): Boolean {
    val firstProduct = first.boxOf("product") ?: return false
    val secondProduct = second.boxOf("product") ?: return false
    val origin = second.origin ?: return false
    val before = first.origin ?: return false
    val sizes = second.wordSizes()

    return origin.productReach != null &&
        overhangOf(second, lines) >= overhangOf(first, lines) + ROOM_GAIN * short &&
        secondProduct.height >= firstProduct.height - 0.5 &&
        origin.leftOut() == before.leftOut() &&
        before.squeezed.map { it.slot }.containsAll(origin.squeezed.map { it.slot }) &&
        first.wordSizes().all { (slot, size) -> sizes[slot]?.let { it >= ROOM_WORDS_KEEP * size - 0.01 } == true }
}

/**
 * The overhang the words make room for in the first build of a loud cut-out: the largest of the crossing steps of [short] that is at most
 * [BREAKOUT_ROOM_SHARE] of the product's extent across the seam; null when none is.
 */
private fun wantedOverhang(document: CreativeDocument, lines: List<SeamLine>, short: Double): Double? {
    val product = document.boxOf("product") ?: return null

    return lines.mapNotNull { line ->
        val extent = if (line.edge.side == EdgeSide.LEFT || line.edge.side == EdgeSide.RIGHT) product.width else product.height

        crossingSteps.map { it * short }.firstOrNull { it <= BREAKOUT_ROOM_SHARE * extent }
    }.maxOrNull()
}

/**
 * The build of a loud cut-out that gives its product room to stand across the seam, after the normal build [first] of [template] ([chosen] by
 * [floorDecided]): a second build in which each column of words begins from the seam by the wanted overhang plus the clearance, kept only where
 * [roomKept] says so, with the sentence [roomNote] in its origin; else [first], unchanged. Only a template that breaks out, at a size that has a seam and
 * is neither the story nor a banner of a made design, and whose product does not yet stand across by the wanted overhang but stands within twice the room of the
 * edge (the room it is given, and as far again as the freed column lets it come), is tried; [tryRoom] builds the second try, which a test counts. The plan's stages
 * read the template as [Template.planReading] and never reach this.
 */
internal fun roomedAtSeam(
    chosen: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    first: BuildResult,
    options: BuildOptions = BuildOptions(),
    tryRoom: (Template, Double) -> BuildResult = { laid, room -> buildWithRetries(laid, format, content, tokens, fonts, bannerShare = null, options = options, seamRoom = room) }
): BuildResult = roomDecided(chosen, format, content, tokens, fonts, first, options, tryRoom).first

/**
 * [roomedAtSeam] with the room it took: the build it keeps and the px from the seam that its words' columns begin at, null where the first build is kept. The
 * angle of the headline is tried on this build with the same room ([tiltedFrom]).
 */
internal fun roomDecided(
    chosen: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    first: BuildResult,
    options: BuildOptions = BuildOptions(),
    tryRoom: (Template, Double) -> BuildResult = { laid, room -> buildWithRetries(laid, format, content, tokens, fonts, bannerShare = null, options = options, seamRoom = room) }
): Pair<BuildResult, Double?> {
    val built = (first as? BuildResult.Built)?.document ?: return first to null

    if (!chosen.productBreaksOut || content.product == null)
        return first to null

    val setup = layoutSetupOf(chosen, format)
    val laid = setup.template
    val shape = aspectClassOf(format.width, format.height)
    val story = format.safeArea != null && laid.directed

    if (setup.virtual || story || laid.layouts[shape]?.bannerPicture != null)
        return first to null

    val lines = seamLinesOf(laid, format)
    val short = min(format.width, format.height).toDouble()
    val wanted = wantedOverhang(built, lines, short) ?: return first to null

    if (lines.isEmpty() || overhangOf(built, lines) >= wanted - 1.0)
        return first to null

    val room = wanted + CLEARANCE * short + ROOM_SLACK

    // The product can come to the edge by no more than the room the words give (the column is cut back by [room]); one that stands further inside is not tried.
    if (-overhangOf(built, lines) > 2 * room)
        return first to null

    val second = (tryRoom(laid, room) as? BuildResult.Built)?.document ?: return first to null

    if (!roomKept(built, second, lines, short))
        return first to null

    return BuildResult.Built(second.copy(origin = second.origin?.copy(roomNote = roomNote(format)))) to room
}
