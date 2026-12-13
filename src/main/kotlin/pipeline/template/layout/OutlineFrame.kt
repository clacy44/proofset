package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.layout.seam.outlineStroke
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import kotlin.math.max
import kotlin.math.min

/**
 * The least share of an outline's longer side that its shorter side makes for it to read as a frame. Measured on the outlines of the editorial direction at every built-in size
 * where the frame reads as one (the landscape, the widescreen and the half page at 0.26 to 0.29, a skyscraper at 0.5 to 0.6) against the full-span outlines of a recorded design that read
 * as a strip beside the seam (0.05 to 0.23).
 */
internal const val OUTLINE_FRAME_ASPECT = 0.25

/**
 * The least share of the window's width, and of its height, that an outline's width and height each make for it to read as a frame of that window and not as a rule along its edge. The
 * outline reaches 0.15 of the window's extent when nothing is in its way, and each time it is cut back to keep clear of the words or the product it keeps three quarters of its reach, so
 * one that had to be cut back at all (to 0.11) is left out.
 */
internal const val OUTLINE_FRAME_SHARE = 0.12

/** The most the widest margin of a frame may be of its narrowest, for the margins to be even. */
internal const val FRAME_MARGIN_EVENNESS = 2.0

/** The least margin, as a share of the artboard's shorter side, a frame keeps from what it frames: a box that touches its subject frames nothing. */
internal const val FRAME_LEAST_MARGIN = 0.004

/**
 * Whether [outer] stands round [inner] with an even margin on all four sides: every margin is at least [least] and the widest is at most [FRAME_MARGIN_EVENNESS] times the
 * narrowest. A box that lies against one side of what it holds, or far from three, is not a frame of it.
 */
internal fun framedBy(outer: Box, inner: Box, least: Double): Boolean {
    val margins = listOf(inner.x - outer.x, inner.y - outer.y, outer.x + outer.width - inner.x - inner.width, outer.y + outer.height - inner.y - inner.height)
    val narrowest = margins.min()

    return narrowest >= least && margins.max() <= FRAME_MARGIN_EVENNESS * narrowest
}

/**
 * Whether the hollow [outline] frames something: the photograph's [window], as a border inset in it with an even margin; the block of [words]; or the [product]'s box, each held by the
 * outline with an even margin ([framedBy]). An outline that lies against the seam beside a window it is not round, and holds neither the words nor the product, frames nothing: it is a stray box.
 */
internal fun framesSomething(outline: Box, window: Box, words: List<Box>, product: Box?, least: Double): Boolean {
    val block = words.takeIf { it.isNotEmpty() }?.let { boxes ->
        val left = boxes.minOf { it.x }
        val top = boxes.minOf { it.y }

        Box(left, top, boxes.maxOf { it.x + it.width } - left, boxes.maxOf { it.y + it.height } - top)
    }

    return framedBy(window, outline, least) || (block != null && framedBy(outline, block, least)) || (product != null && framedBy(outline, product, least))
}

/**
 * The box [layer] covers as the seam's own outline reads it (the turn of copyBoxesOf in seam/SeamPlace.kt, which is private there): a text, a button or a logo turned about its center, a badge by its rotation.
 */
private fun turnedBoxOf(layer: Layer): Box =
    if (layer is Layer.Badge) turned(layerBox(layer), layer.rotation) else turnedAbout(layerBox(layer), layer)

/**
 * The border of [window] ([insetFrameOf]) that covers none of the words and buttons, as they are drawn (turned where the headline is), and the located product of this build, and runs along no edge of the logo's plate or the badge (as it is turned), which lie over it, or
 * null when none is clear. Null where the build does not know where the product is (no located subject and no cut-out layer): nothing could keep a frame off a product that is not placed.
 */
private fun LayoutBuilder.framedInWindow(window: Box): Box? {
    val artboard = Box(0.0, 0.0, frame.width, frame.height)
    val visible = intersect(window, artboard) ?: return null
    val product = productBox() ?: return null
    val avoid = layers.filter { it is Layer.Text || it is Layer.Cta }.map { turnedBoxOf(it) } + product.padded(FRAME_PRODUCT_PAD)
    val edges = layers.filter { it is Layer.Badge || it.slot == "logo-plate" }.map { turnedBoxOf(it) }

    return insetFrameOf(visible, outlineStroke(frame), CLEARANCE * frame.u, avoid, edges)
}

/** What a border laid inside the photograph's window is called in a sentence. */
private const val FRAME_DEVICE = "frame inside the photograph"

/** The slot of the rider an outline layer belongs to: "rider-1" for "rider-1-outline". */
private val riderSlot = Regex("rider-\\d+")

/** Whether an [outline] of this box reads as a frame of the [window]: both its sides are at least [OUTLINE_FRAME_SHARE] of the window's, and its shorter side is at least [OUTLINE_FRAME_ASPECT] of its longer. */
internal fun readsAsFrame(outline: Box, window: Box): Boolean {
    val shorter = min(outline.width, outline.height)
    val longer = max(outline.width, outline.height)

    return outline.width >= OUTLINE_FRAME_SHARE * window.width &&
        outline.height >= OUTLINE_FRAME_SHARE * window.height &&
        shorter >= OUTLINE_FRAME_ASPECT * longer - OUTLINE_EDGE_TOLERANCE
}

/** How far a measured side may fall short of a limit and still meet it (rounding of a polygon's box). */
private const val OUTLINE_EDGE_TOLERANCE = 1e-6

/**
 * Takes out each hollow outline of a seam's rider that does not read as a frame of the photograph it stands on ([readsAsFrame]): what the outline was cut back to, to keep clear of
 * the words or the product, left a strip beside the seam. Each is listed among what the build left out, as an outline that had no room is, and the origin's [LayoutBuilder.outlineNote] says so in one sentence too. A stray outline that is laid as a border of the window is
 * told in the note once, and a piece of the same rider that is left out is listed under its own slot.
 * A hairline of a diagonal or an arc seam (a filled polygon) is not an outline of this kind.
 */
internal fun LayoutBuilder.dropOutlineStrips() {
    if (!options.framedOutlines)
        return

    val window = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" }?.let { Box(it.x, it.y, it.width, it.height) } ?: return
    val outlines = layers.filterIsInstance<Layer.Shape>().filter { outlineSlot.matches(it.slot.orEmpty()) && it.fill == null }
    val words = layers.filter { it is Layer.Text || it is Layer.Cta }.map { Box(it.x, it.y, it.width, it.height) }
    val least = FRAME_LEAST_MARGIN * frame.u
    val strips = outlines.filter { !readsAsFrame(Box(it.x, it.y, it.width, it.height), window) }
    val stray = outlines.filter { it !in strips && !framesSomething(Box(it.x, it.y, it.width, it.height), window, words, productBox(), least) }

    if (strips.isEmpty() && stray.isEmpty())
        return

    // A box that frames nothing is laid as a border of the photograph's window instead, where the border crosses nothing; one rider's outline is laid so, the others are left out.
    var onPhotograph = false
    val ground by lazy { groundColors() }
    val laid = stray.takeIf { options.insetFrames }?.firstNotNullOfOrNull { outline ->
        framedInWindow(window)?.let { border ->
            if (ground.under(layers.indexOfFirst { it === outline }, border).photograph) {
                onPhotograph = true
                null
            } else
                outline to border
        }
    }
    // A box refused because it would lie on the photograph is taken out and told in the device note only: it is not listed among what the layout left out, which the fit of the words reads.
    val refused = if (onPhotograph) stray else emptyList()

    if (onPhotograph)
        deviceNotes += photographSentence(FRAME_DEVICE, true)

    if (laid != null) {
        val (outline, border) = laid
        val at = layers.indexOfFirst { it === outline }

        layers[at] = outline.copy(
            x = border.x,
            y = border.y,
            width = border.width,
            height = border.height,
            points = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
        )
    }

    // The outline that was laid is told once, as a mend is: it is a different device in a different place from the one the seam wrote.
    val told = laid?.let { "The outline is laid as a border inside the photograph's window: on the seam it would frame nothing." }
    val gone = strips + stray.filter { it !== laid?.first }

    if (gone.isEmpty()) {
        outlineNote = told

        return
    }

    layers.removeAll { layer -> gone.any { it === layer } }
    // A piece of the rider whose outline was laid is listed under its own slot, so that it is not read as the frame that is drawn under the rider's.
    val laidRider = laid?.first?.slot?.let { riderSlot.find(it)?.value }
    fun slotOf(piece: Layer.Shape): String = riderSlot.find(piece.slot.orEmpty())?.value.orEmpty().takeUnless { it == laidRider } ?: piece.slot.orEmpty()

    dropped += strips.map { DroppedSlot(slotOf(it), "the seam's outline was left out: it would show as a strip beside the seam, not as a frame", DropKind.NO_ROOM) }
    val unplaced = stray.filter { it !== laid?.first && it !in refused }
    dropped += unplaced.map { DroppedSlot(slotOf(it), "the seam's outline was left out: it frames neither the photograph, the words nor the product", DropKind.NO_ROOM) }
    val word = aspectClassOf(format).subject
    val other = if (laid == null) "outline" else "other outline"

    val left = when {
        strips.isNotEmpty() -> "The $word draws no $other on the seam: it would show as a strip beside the seam, not as a frame."
        unplaced.isNotEmpty() -> "The $word draws no $other on the seam: it would frame neither the photograph, the words nor the product."
        else -> null
    }

    outlineNote = listOfNotNull(told, left).joinToString(" ").ifEmpty { null }
}
