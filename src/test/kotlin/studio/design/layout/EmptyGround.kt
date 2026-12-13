package io.github.clacy44.creative.studio.design.layout

/** A box of a tile in pixels, measured from the tile's top left corner. */
internal data class GroundBox(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double
) {

    val right: Double get() = x + width

    val bottom: Double get() = y + height

    val area: Double get() = width * height
}

/** What counts as larger: a rectangle must beat the best by more than this many square pixels, so that float noise decides nothing. */
private const val EPSILON = 1e-6

/** The cells that the edges of the covers cut a tile into, and whether each cell lies under a cover: the columns' and rows' edges, and the cells row by row. */
private class CoverGrid(width: Double, height: Double, covers: List<GroundBox>) {
    val xs: List<Double> = edges(width, covers.flatMap { listOf(it.x, it.right) })
    val ys: List<Double> = edges(height, covers.flatMap { listOf(it.y, it.bottom) })
    val covered: List<BooleanArray> = List(ys.size - 1) { row ->
        BooleanArray(xs.size - 1) { column ->
            covers.any { it.x < xs[column + 1] && it.right > xs[column] && it.y < ys[row + 1] && it.bottom > ys[row] }
        }
    }

    private fun edges(high: Double, cuts: List<Double>): List<Double> = (cuts.filter { it > 0.0 && it < high } + 0.0 + high).distinct().sorted()
}

/**
 * The largest rectangle of a [width] by [height] tile that meets none of [covers]: a rectangle that no layer reaches into, so that only the
 * ground lies under it. A cover that only touches the rectangle along an edge does not meet it. The tile's ground layers are not covers.
 * When two rectangles are equally large the first found, from the left and then from the top, is taken. A tile with no cover is empty whole.
 */
internal fun largestEmptyRectangle(width: Double, height: Double, covers: List<GroundBox>): GroundBox {
    val grid = CoverGrid(width, height, covers)
    var best = GroundBox(0.0, 0.0, 0.0, 0.0)

    for (first in 0 until grid.xs.size - 1) {
        val blocked = BooleanArray(grid.ys.size - 1)

        for (last in first until grid.xs.size - 1) {
            for (row in blocked.indices)
                if (grid.covered[row][last]) blocked[row] = true

            var start = 0

            while (start < blocked.size) {
                if (blocked[start]) {
                    start++
                    continue
                }

                var end = start

                while (end + 1 < blocked.size && !blocked[end + 1])
                    end++

                val found = GroundBox(grid.xs[first], grid.ys[start], grid.xs[last + 1] - grid.xs[first], grid.ys[end + 1] - grid.ys[start])

                if (found.area > best.area + EPSILON)
                    best = found

                start = end + 1
            }
        }
    }

    return best
}

/** The area of the tile that [covers] reach, each point counted once. */
internal fun coveredArea(width: Double, height: Double, covers: List<GroundBox>): Double {
    val grid = CoverGrid(width, height, covers)
    var area = 0.0

    for (row in 0 until grid.ys.size - 1)
        for (column in 0 until grid.xs.size - 1)
            if (grid.covered[row][column]) area += (grid.xs[column + 1] - grid.xs[column]) * (grid.ys[row + 1] - grid.ys[row])

    return area
}
