package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import java.awt.geom.Ellipse2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** The largest a disc on the seam is, as a diameter in shares of the artboard's short side. */
internal const val DISC_MAX_SIZE = 0.21

/**
 * The smallest a disc on the seam is, as a diameter in shares of the artboard's short side: a button of a directed plan
 * that has less room than this is drawn as a pill, and a disc that is drawn is at least this large.
 */
internal const val DISC_MIN_SHARE = 0.14

/** The smallest a disc on the seam is, as a diameter in pixels: a label of two or three words must stay readable. */
internal const val DISC_MIN_PX = 96.0

/** The nearest to the seam's start the disc's center is set, as a share of the seam's length. */
internal const val DISC_T_MIN = 0.12

/** The furthest from the seam's start the disc's center is set, as a share of the seam's length. */
internal const val DISC_T_MAX = 0.88

/** The step, as a share of the seam's length, in which the disc is slid along the seam. */
internal const val DISC_T_STEP = 0.04

/**
 * How far the disc keeps from the box of the logo and of the badge, as a share of the disc's diameter: two round things
 * of one color side by side read as a mistake, so a position nearer than this to either is not taken.
 */
internal const val DISC_KEEP_FROM_ROUND_THINGS = 0.5

/**
 * How far from the axis of the words the disc's center may lie, as a share of its diameter, where the seam runs across the frame (its
 * edge more horizontal than vertical): the disc rides the seam where it is over the words' axis (centered words, a centered disc;
 * words at the start, a disc that starts where they do). Where the seam runs down the frame, beside the words, no position on it has
 * the words' x, and the disc stands on the seam at the position nearest its own.
 */
internal const val DISC_AXIS_TOLERANCE = 0.5

/** How close two positions along the seam are when they are taken to be the same one. */
private const val SAME_POSITION = 1e-9

/** px: how far a button's width and height may differ and the button still be a disc. */
private const val ROUND_TOLERANCE = 0.5

/** What [discOnSeam] did with the circle button. */
internal enum class DiscPlace {
    /** The seam does not ask for a disc. */
    NOT_ASKED,

    /** The button's center was set on the seam where its stack had put it along the seam. */
    ON_SEAM,

    /** The button's center was set on the seam, slid along it off the product, the words, the logo or the badge. */
    SLID,

    /** The button is wider than [DISC_MAX_SIZE] of the short side and was not moved. */
    TOO_LARGE,

    /** The button is narrower than [DISC_MIN_PX] and was not moved. */
    TOO_SMALL,

    /**
     * No position along the seam was free, or the layout has no seam line or no button, or the button is not round (a pill);
     * the button was not moved.
     */
    NO_ROOM
}

/**
 * Sets the center of the circle button ([layers]' cta layer) on the seam ([lines], the first one, as it is drawn, which may
 * have yielded to the product) when the seam asks for it ([SeamSpec.discOnSeam]): at the position along the seam where
 * its stack put it, else slid along the seam, nearer positions first, in steps of [DISC_T_STEP] between [DISC_T_MIN] and
 * [DISC_T_MAX], to the first where the disc, grown by the clearance, meets neither the [product] nor what a text draws
 * ([drawn] gives the bounds of the lines of a text layer as drawn, the layer's box by default), nor the box of the logo or
 * the badge, keeps [DISC_KEEP_FROM_ROUND_THINGS] of its diameter from the box of the logo and of the badge, and lies
 * inside the safe area.
 * Where the seam runs across the frame (its edge more horizontal than vertical) only positions on the axis of the words are taken
 * ([DISC_AXIS_TOLERANCE]); where it runs down the frame every position is a candidate, the nearest to the button's own first. A button wider than [DISC_MAX_SIZE] of the short
 * side or narrower than [DISC_MIN_PX] is not a disc for the seam, and a button with no free place stays where its stack put it,
 * for the ladder that returns it to the words' column.
 */
internal fun discOnSeam(
    layers: MutableList<Layer>,
    seam: SeamSpec?,
    lines: List<SeamLine>,
    frame: Frame,
    product: Box?,
    drawn: (Layer.Text) -> Box = { layerBox(it) }
): DiscPlace {
    if (seam == null || !seam.discOnSeam)
        return DiscPlace.NOT_ASKED

    val line = lines.firstOrNull() ?: return DiscPlace.NO_ROOM
    val index = layers.indexOfFirst { it is Layer.Cta && it.slot == "cta" }
    val button = layers.getOrNull(index) as? Layer.Cta ?: return DiscPlace.NO_ROOM

    if (abs(button.width - button.height) > ROUND_TOLERANCE)
        return DiscPlace.NO_ROOM

    val diameter = min(button.width, button.height)

    if (diameter > DISC_MAX_SIZE * frame.u)
        return DiscPlace.TOO_LARGE

    if (diameter < DISC_MIN_PX)
        return DiscPlace.TOO_SMALL

    val edge = line.edge
    val center = Vec(button.x + button.width / 2, button.y + button.height / 2)
    val start = (((center - edge.start) dot edge.direction) / edge.length).coerceIn(DISC_T_MIN, DISC_T_MAX)
    val round = layers.mapNotNull { layer ->
        when (layer) {
            is Layer.Logo -> layerBox(layer)
            is Layer.Badge -> turned(layerBox(layer), layer.rotation)
            else -> null
        }
    }
    val blocked = buildList {
        addAll(listOfNotNull(product))
        addAll(round)
        layers.mapNotNullTo(this) { layer -> (layer as? Layer.Text)?.let { turnedAbout(drawn(it), it) } }
    }
    val across = abs(edge.direction.x) > abs(edge.direction.y)
    val axis = if (across) axisOf(layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }, diameter) else null
    val free = positionsAround(start)
        .filter { axis == null || abs(line.point(it).x - axis) <= DISC_AXIS_TOLERANCE * diameter }
        .firstOrNull { isFree(line.point(it), diameter, blocked, round, frame) } ?: return DiscPlace.NO_ROOM

    val at = line.point(free)
    layers[index] = button.copy(x = at.x - button.width / 2, y = at.y - button.height / 2)

    return if (abs(free - start) < SAME_POSITION) DiscPlace.ON_SEAM else DiscPlace.SLID
}

/**
 * The x of the center of a disc of [diameter] on the axis of the words of [headline]: the middle of its box when centered, the
 * disc's side on the box's side when at the start or the end; null when there is no headline.
 */
private fun axisOf(headline: Layer.Text?, diameter: Double): Double? = headline?.let {
    val box = turnedAbout(layerBox(it), it)

    when (it.align) {
        HAlign.LEFT -> box.x + diameter / 2
        HAlign.CENTER -> box.x + box.width / 2
        HAlign.RIGHT -> box.x + box.width - diameter / 2
    }
}

/**
 * Whether a disc of [diameter] centered at [at] lies inside the safe area of [frame], meets, grown by the clearance, none
 * of the boxes of [blocked], and lies [DISC_KEEP_FROM_ROUND_THINGS] of its diameter or more from each box of [round].
 */
private fun isFree(at: Vec, diameter: Double, blocked: List<Box>, round: List<Box>, frame: Frame): Boolean {
    val radius = diameter / 2
    val safe = frame.safe

    val inside =
        at.x - radius >= safe.x &&
        at.x + radius <= safe.x + safe.width &&
        at.y - radius >= safe.y &&
        at.y + radius <= safe.y + safe.height

    val room = CLEARANCE * frame.u
    val grown = Ellipse2D.Double(at.x - radius - room, at.y - radius - room, diameter + 2 * room, diameter + 2 * room)

    val apart = round.all { distance(at, it) - radius >= DISC_KEEP_FROM_ROUND_THINGS * diameter }

    return inside && apart && blocked.none { grown.intersects(it.x, it.y, it.width, it.height) }
}

/** How far the point [at] lies from the box [box] (0 inside it). */
private fun distance(at: Vec, box: Box): Double =
    hypot(maxOf(box.x - at.x, 0.0, at.x - (box.x + box.width)), maxOf(box.y - at.y, 0.0, at.y - (box.y + box.height)))

/**
 * [start], then the positions [DISC_T_STEP] apart on either side of it inside the seam's range, the nearer first and the
 * later one first on a tie.
 */
private fun positionsAround(start: Double): List<Double> = buildList {
    add(start)

    var k = 1

    while (start - k * DISC_T_STEP >= DISC_T_MIN || start + k * DISC_T_STEP <= DISC_T_MAX) {
        if (start + k * DISC_T_STEP <= DISC_T_MAX)
            add(start + k * DISC_T_STEP)

        if (start - k * DISC_T_STEP >= DISC_T_MIN)
            add(start - k * DISC_T_STEP)

        k++
    }
}
