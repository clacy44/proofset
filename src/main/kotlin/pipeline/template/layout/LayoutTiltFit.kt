package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.StackSpec
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The angle of a tilted headline, in degrees: one angle for every size, never written by the model. */
internal const val HEADLINE_TILT_DEGREES = 6.0

/** The rotation a tilted headline is written with: counterclockwise, so that the block rises toward the end of its lines. */
internal const val HEADLINE_TILT_ROTATION = -HEADLINE_TILT_DEGREES

/** The share of the level headline's size that a tilted build must keep to be kept (see [tiltDecided]). */
internal const val TILT_KEEP = 0.80

/** A wide banner under this many px tall keeps its headline level and is not even tried: the turned block costs it too much of its height. */
internal const val TILT_MIN_BANNER_HEIGHT = 200


/**
 * A headline block that is turned: its own box is [width] by [height] (the text is laid out in [width]), and the turned
 * axis-aligned box that the fit reserves is [turned].
 */
internal class TiltedBlock(
    val width: Double,
    val height: Double,
    val lines: Int,
    val turned: Box
)

/** What one try at a tilted headline gives: its block and the fit that reserves its turned box, or why it does not fit. */
internal sealed interface TiltTry {
    class Fitted(
        val block: TiltedBlock,
        val fit: ItemFit.Fits
    ) : TiltTry

    class Refused(val detail: MisfitDetail) : TiltTry
}

/** Whether [entry] is the headline of a build that sets it at an angle: the template asks for it and the builder is told to. */
internal fun LayoutBuilder.asksTilt(entry: Entry): Boolean = tiltHeadline && entry.item.slot == "headline" && entry.item.style.tilt

/**
 * The tilted headline [entry] at [size] in the column [box]: the text is laid out in the width that leaves room for the turned
 * block (the column less the block's height times the sine of the angle, over its cosine), and the block is no wider than
 * its widest line and the slack that balancing leaves ([BALANCE_SLACK_EM]), or the whole laid width when that breaks the text
 * differently. The headline is not balanced after this. The fit reserves the turned box of the block, so what it reserves is
 * what the layer takes (the turned box is [TiltedBlock.turned]); a text that takes more lines turned than level does not fit.
 * [maxLines] is the limit of the template at this size ([maxLinesAt]).
 */
internal fun LayoutBuilder.tiltTry(entry: Entry, stack: StackSpec, box: Box, size: Double, maxLines: Int?): TiltTry {
    val style = entry.item.style
    val angle = Math.toRadians(HEADLINE_TILT_DEGREES)
    fun laidAt(width: Double, limit: Int?) = measureText(
        text = entry.text,
        fontRef = entry.font,
        size = size,
        width = width,
        renderContext = renderContext,
        lineHeight = style.lineHeight,
        letterSpacing = style.letterSpacing,
        maxLines = limit,
        transform = style.transform,
        accent = accentOf(entry, size),
        align = stack.align
    )

    val level = laidAt(box.width, maxLines) ?: return TiltTry.Refused(whyNotText(entry, size, box.width))
    var height = level.height
    var across = (box.width - height * sin(angle)) / cos(angle)
    var set = laidAt(across, maxLines) ?: return TiltTry.Refused(whyNotText(entry, size, across))

    if (set.height > height + 0.01) {
        height = set.height
        across = (box.width - height * sin(angle)) / cos(angle)
        set = laidAt(across, maxLines) ?: return TiltTry.Refused(whyNotText(entry, size, across))
    }

    if (set.lines > level.lines) {
        val detail = MisfitDetail("turned, the headline would take ${set.lines} lines at ${size.toInt()} px, and it takes ${level.lines} level; this column allows ${level.lines}", set.height, level.height)

        return TiltTry.Refused(detail)
    }

    val snug = min(across, set.width + BALANCE_SLACK_EM * size)
    val width = if (laidAt(snug, maxLines)?.lines == set.lines) snug else across
    val lines = max(style.maxLines, set.lines)
    val trial = textLayerAt(entry, stack, 0.0, 0.0, width, height, size, lines).copy(rotation = HEADLINE_TILT_ROTATION)
    val turned = turnedAbout(layerBox(trial), trial)
    val ink = turnedAbout(measureLayer(trial, renderContext).bounds, trial)
    val fit = ItemFit.Fits(
        width = turned.width,
        height = turned.height,
        inkAbove = turned.y - ink.y,
        inkBelow = ink.y + ink.height - (turned.y + turned.height)
    )

    return TiltTry.Fitted(TiltedBlock(width, height, set.lines, turned), fit)
}

/** The fit of the tilted headline [entry] at [size]: the turned box it reserves, or why the text does not fit turned ([tiltTry]). */
internal fun LayoutBuilder.tiltedHeadlineFit(entry: Entry, stack: StackSpec, box: Box, size: Double, maxLines: Int?): ItemFit =
    when (val tried = tiltTry(entry, stack, box, size, maxLines)) {
        is TiltTry.Fitted -> tried.fit
        is TiltTry.Refused -> ItemFit.Misfit { tried.detail }
    }

/**
 * The layer of the tilted headline [entry] as the stack [placed] it: the turned box the fit reserved stands at [y] on the column's
 * aligned edge ([extentX]), and the block, turned about its own center, which is the center of that box, fills it. The box is what
 * the badge and the product keep clear of, so it is recorded as the copy's box.
 */
internal fun LayoutBuilder.tiltedHeadlineLayer(entry: Entry, stack: StackSpec, box: Box, y: Double, placed: PlacedItem): Layer.Text {
    val tried = tiltTry(entry, stack, box, placed.size, maxLinesAt(entry, placed.size))
    val set = checkNotNull(tried as? TiltTry.Fitted) { "the headline fitted turned at ${placed.size} px and does not now" }
    val block = set.block
    val outer = Box(
        x = extentX(stack.align, box, placed.width),
        y = y,
        width = placed.width,
        height = placed.height
    )
    val layer = textLayerAt(
        entry = entry,
        stack = stack,
        x = outer.x + (outer.width - block.width) / 2,
        y = outer.y + (outer.height - block.height) / 2,
        width = block.width,
        height = block.height,
        size = placed.size,
        lines = max(entry.item.style.maxLines, block.lines)
    )

    headlineSize = placed.size
    copyBoxes += outer
    wantedAccent(entry, placed.size)?.let { if (faceLost(entry, it)) droppedAccentFace = true }

    // A turned headline that falls on one line keeps its accent on the word its line would have colored, as a level one does (accentKeptOnOneLine).
    return accentKeptOnOneLine(
        layer.copy(
            rotation = HEADLINE_TILT_ROTATION,
            fit = TextFit(min(entry.minSize, placed.size), placed.size, max(entry.item.style.maxLines, block.lines))
        )
    )
}
