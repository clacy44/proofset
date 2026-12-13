package io.github.clacy44.creative.pipeline.template.layout.seam

/**
 * A corner of the artboard, where a corner mark is anchored. The entries run in the order of a rider's place along 0 to
 * 1 ([cornerAt]), a quarter each, so that a place below a half is on the diagonal from the top left to the bottom right
 * corner (the one that starts at the top of the start side) and a place from a half on is on the other.
 */
enum class FrameCorner(
    val atRight: Boolean,
    val atBottom: Boolean,
    val words: String
) {

    TOP_LEFT(false, false, "top left"),
    BOTTOM_RIGHT(true, true, "bottom right"),
    TOP_RIGHT(true, false, "top right"),
    BOTTOM_LEFT(false, true, "bottom left");

    /** The corner at the other end of this corner's diagonal. */
    val opposite: FrameCorner
        get() = entries[ordinal xor 1]

    /** The first corner of the other diagonal: the one that starts the diagonal this corner does not lie on. */
    val otherDiagonal: FrameCorner
        get() = entries[(ordinal + 2) % entries.size]

    /** The place along 0 to 100, in percent, at the middle of this corner's quarter. */
    val centerPercent: Int
        get() = ordinal * QUARTER_PERCENT + QUARTER_PERCENT / 2
}

/** The share of the places along 0 to 100, in percent, that one corner takes. */
private const val QUARTER_PERCENT = 25

/** The corner a rider with the place [at], a share from 0 to 1, names: the first quarter the top left, then each in turn. */
internal fun cornerAt(at: Double): FrameCorner {
    val corners = FrameCorner.entries

    return corners[(at * corners.size).toInt().coerceIn(0, corners.lastIndex)]
}
