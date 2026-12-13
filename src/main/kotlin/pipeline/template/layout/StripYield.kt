package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.Template
import java.util.Locale
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf

/**
 * What a strip gives up, in this order and each only as far as its floor, so that its headline reads in the set's case at every strip: the button
 * loses its arrow ([noArrow]), the picture goes down to [STRIP_PICTURE_FLOOR] of the strip's width (a share, not a field of this), the headline may be set down to
 * [headlineFloor] px, and it may take two lines ([twoLines]). The logo plate's padding is not on this list: the plate is laid after the words and keeps clear of them,
 * so it takes none of their width. Only when all of these fail does the strip fall back to the family's own type.
 */
internal class StripYield(
    val noArrow: Boolean = false,
    val headlineFloor: Double? = null,
    val twoLines: Boolean = false,
    /** Where the button's left edge stands, when the words' column is to reach it ([withWordsToButton]); null leaves the column as the layout has it. */
    val buttonStart: Double? = null
) {

    /** This with the words' column reaching to a button that stands at [start]. */
    fun reaching(start: Double): StripYield = StripYield(noArrow, headlineFloor, twoLines, start)
}

/** What a build gives up when nothing is asked: nothing. */
internal val NO_YIELD = StripYield()

/** The least size a strip's headline is set at when it gives way, in px: the least a person can read at the strip's own scale (the 320 by 50 strip's own floor is 10 px, 8 px as a last resort). */
internal const val STRIP_HEADLINE_LEAST = 9.0

/** One step of the ladder: what the strip gives up and the share of its width the picture takes then (null: as the build that came before has it). */
private class Rung(val yielded: StripYield, val picture: Boolean)

/**
 * The build of a strip of a directed template whose headline fell back to the family's own type ([STRIP_FAMILY_NOTE]) when given way to by what a strip may give up ([StripYield]),
 * rung by rung: the button without its arrow, then the picture at [STRIP_PICTURE_FLOOR], then the headline down to [STRIP_HEADLINE_LEAST] on one line or two, whichever sets it larger (a tie goes to one line). The first rung whose headline
 * keeps the set's case and that leaves out and squeezes nothing the family build did not is the result; null when none is, and the family's own type stands as it was.
 */
internal fun stripYielded(
    laid: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    tilted: Boolean,
    built: BuildResult.Built,
    levelShare: Double?
): BuildResult.Built? {
    if (!options.yieldStrips || aspectClassOf(format.width, format.height) != AspectClass.STRIP || !laid.directed)
        return null

    if (built.document.origin?.stripNote != STRIP_FAMILY_NOTE)
        return null

    // A picture that is not on the right of the strip is not narrowed: the strip keeps its own, and the other rungs are tried as they are.
    val narrowable = laid.layouts[AspectClass.STRIP]?.familyPictureShare(frameOf(format)) != null
    val rungs = listOf(
        Rung(StripYield(noArrow = true), picture = false),
        Rung(StripYield(noArrow = true), picture = true),
        Rung(StripYield(noArrow = true, headlineFloor = STRIP_HEADLINE_LEAST, twoLines = true), picture = true)
    )

    for (rung in rungs) {
        // The first rung keeps the picture as the build that came before laid it: with the share that build used,
        // none when it kept the family's layout.
        val wanted = if (!rung.picture) levelShare else if (narrowable) STRIP_PICTURE_FLOOR else null
        val tried = buildWithRetries(laid, format, content, tokens, fonts, bannerShare = wanted, options = options.yielding(rung.yielded), tilted = tilted)

        if (tried !is BuildResult.Built)
            continue

        options.counts?.let { c -> options.stripTrace?.add("rung counts: ${c.builds} builders, ${c.fits} fits so far") }
        options.stripTrace?.add("a strip gave way: arrow ${if (rung.yielded.noArrow) "dropped" else "kept"}, picture ${if (narrowable && rung.picture) "15 percent" else "as it was"}, headline floor ${rung.yielded.headlineFloor ?: "none"}, two lines ${rung.yielded.twoLines}: ${if (tried.document.origin?.stripNote == null) "taken" else "refused"}")

        if (tried.document.origin?.stripNote == null && tried.document.leavesNoMoreThan(built.document))
            return closedUp(tried, rung.yielded, wanted, laid, format, content, tokens, fonts, options, tilted)
    }

    return null
}

/**
 * This strip layout with the headline's column reaching to the button that stands at [buttonStart], [BUTTON_AIR] of the width short of it, where it
 * is narrower: a strip that gives way lays its parts side by side with the strip's usual gap and no empty span between the words and the button. A column that already reaches that far,
 * or stands right of the button, is left as it is.
 */
internal fun ClassLayout.withWordsToButton(frame: Frame, buttonStart: Double): ClassLayout =
    copy(
        stacks = stacks.map { stack ->
            val box = frame.box(stack.box)
            val width = buttonStart - BUTTON_AIR * frame.width - box.x
            val reaches = stack.items.none { it.slot == "headline" } || box.x >= buttonStart || width <= box.width

            if (reaches) stack else stack.copy(box = BoxSpec(x = lengthOf(box.x), y = lengthOf(box.y), w = lengthOf(width), h = lengthOf(box.height), anchor = stack.box.anchor))
        }
    )

/** A length of [value] px, written so that the length grammar reads it back. */
private fun lengthOf(value: Double): String = String.format(Locale.ROOT, "%.3fpx", value)

/** px: the rounding a column's end, written to three decimals, may be off by. */
private const val CLEAR_TOLERANCE = 0.01

/**
 * [tried], a strip that gave way, with the words' column reaching to the button where an empty span wider than the strip's usual gap lies between the words and the button (the button
 * hugs a label smaller than the largest one the layout is measured with): built again with the column reaching to where the button stands, and kept if it still reads in the set's case,
 * leaves out nothing more than [tried] does, sets the headline no smaller and keeps the strip's usual gap ([BUTTON_AIR]) from the button; else [tried] itself.
 */
private fun closedUp(
    tried: BuildResult.Built,
    yielded: StripYield,
    share: Double?,
    laid: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    tilted: Boolean
): BuildResult.Built {
    val headline = tried.document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return tried
    val button = tried.document.layers.filterIsInstance<Layer.Cta>().firstOrNull() ?: return tried
    val empty = button.x - (headline.x + headline.width)

    if (empty <= BUTTON_AIR * format.width + 1.0 || button.x < headline.x)
        return tried

    val again = buildWithRetries(laid, format, content, tokens, fonts, bannerShare = share, options = options.yielding(yielded.reaching(button.x)), tilted = tilted)

    if (again !is BuildResult.Built || again.document.origin?.stripNote != null || !again.document.leavesNoMoreThan(tried.document))
        return tried

    val wider = again.document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return tried
    val standing = again.document.layers.filterIsInstance<Layer.Cta>().firstOrNull() ?: return tried
    val clear = wider.x + wider.width <= standing.x - BUTTON_AIR * format.width + CLEAR_TOLERANCE
    val larger = wider.fontSize >= headline.fontSize - 0.01

    return if (clear && larger) again else tried
}
