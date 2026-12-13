package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.flatColor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nameOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.opacityAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.Shape
import java.awt.geom.Area as ShapeArea
import java.awt.geom.PathIterator
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// A texture mark (MarkShapes.kt) is many small shapes that keep off the words and the product; the region map leaves
// them out ([surfacesOf]), so they neither make nor hide a leftover. Leftover pieces. Two measures of what a built
// document's filled shapes leave: a filled decoration with straight sides must not be mostly off the artboard (R6c:
// [cutMeasures], refused by [cutFindings]), and what the filled shapes leave of the background and of the photograph
// must hold no thin strip (R6a: [regionMap], [sliverMeasures], refused by [sliverFindings]). No thickness alone
// separates the strips it must refuse from the designs on file that it must pass (see NOTES.md); thickness and length
// together do: a thin leftover is a strip only when it is at least [SLIVER_MIN_LENGTH] cells long.

/**
 * The least share of its own drawn area that a rotated rectangle or a polygon (a slant, a band, a corner, a triangle)
 * may have on the artboard (R6c); 0.75 is the midpoint of the two measured rows it lies between and the cap (Golden
 * Slant, tall, panel 1: 0.500; every polygon of the 33 designs the rule must pass: 1.000). An upright rectangle is
 * never a stub, as what the edge leaves of one is a rectangle, and an ellipse or an arch cut by the edge is a device
 * ([cutMeasures]); only a shape that runs off exactly one edge and shows is one ([isStub]).
 */
const val PICTURE_MIN_ON_ARTBOARD = 0.75

/**
 * The least part of the artboard's own area (two hundredths of a percent: about 233 square pixels on 1080x1080, about
 * 19 on 160x600) that the part of a shape on the artboard must cover for the shape to count as showing
 * ([CutMeasure.visible]). Measured case: the corner triangle of the stored design Faded Triangle Horizon (skyscraper
 * panel 3) leaves a wedge of about 6 square pixels on 160x600, which nobody can see.
 */
const val PICTURE_MIN_STUB_AREA = 0.0002

/**
 * The short side, in points, of the map of regions of one document. An artboard with a shorter side is mapped at one
 * point to the pixel.
 */
const val PICTURE_MAP_SIDE = 288

private const val NO_REGION = -1

/**
 * A large squared distance for a cell with nothing outside its row or column yet, small enough that adding a square to
 * it loses nothing.
 */
private const val FAR = 1e12

/**
 * What one layer, or the artboard's background, paints in the flat picture: its [name] in a sentence, its [outline] and
 * fill, and the [key] that two surfaces share when they are one region where they touch.
 */
private class Surface(
    val name: String,
    val key: Any,
    val outline: Shape,
    val fill: Fill?,
    val box: Box,
    val opacity: Double,
    val panel: Boolean
) {

    private val bounds = outline.bounds2D

    /**
     * Whether the surface shows at [point]: the point is inside its outline and the fill there is not entirely clear.
     */
    fun paintsAt(point: Point2D): Boolean {
        val inside = bounds.contains(point) && outline.contains(point)

        if (!inside)
            return false

        val alpha = opacity * (fill?.let { opacityAt(it, box, point) } ?: 1.0)

        return alpha > 0.0
    }
}

/**
 * One connected region of the flat picture of one document: what it is, how much of the artboard it takes, how thick it
 * is, where it lies and what lies next to it.
 */
internal class Region(
    val what: String,
    val points: Int,
    val share: Double,
    val thickness: Double,
    val rows: IntRange,
    val columns: IntRange,
    /** The names of the (up to two) layers that lie longest along the region's edge, bottom layer first. */
    val between: List<String>,
    /**
     * The panel whose size decides the region: the region itself when it is a panel, or else the topmost panel of
     * [between]; null when there is none.
     */
    val panel: String?,
    /** The longer side of the region's bounding box, in cells of the plan's grid ([GRID] to a side). */
    val length: Double = 0.0
)

/**
 * How much of one filled decoration with straight sides of one size lies on the artboard, as a share of its own drawn
 * area; [name] is what a sentence calls the layer. [edges] is the number of artboard edges its drawn outline passes,
 * and [visible] is whether the part on the artboard is at least [PICTURE_MIN_STUB_AREA] of the artboard.
 */
internal class CutMeasure(
    val shape: AspectClass,
    val where: String,
    val name: String,
    val share: Double,
    val edges: Int,
    val visible: Boolean
)

/**
 * [share] in whole hundredths of a percent: finer than a sentence shows, and the same for a half and for the half that
 * the four decimals of a decoration's points leave just under it.
 */
private fun basisPoints(share: Double): Int = (share * 10_000).roundToInt()

/**
 * The whole percent of the shape that is on the artboard, rounded down so that a shape under [PICTURE_MIN_ON_ARTBOARD]
 * never reads as the limit itself.
 */
private val CutMeasure.percentOn: Int get() = basisPoints(share) / 100

/**
 * Whether the shape is a stub: under [PICTURE_MIN_ON_ARTBOARD] of it is on the artboard, it runs off exactly one edge,
 * and something of it is on the artboard.
 */
internal fun CutMeasure.isStub(): Boolean = share < PICTURE_MIN_ON_ARTBOARD && edges == 1 && visible

private class Component(
    surfaces: Int,
    val group: Int
) {

    var points = 0
    var minX = Int.MAX_VALUE
    var maxX = 0
    var minY = Int.MAX_VALUE
    var maxY = 0
    val owned = IntArray(surfaces)
    val touching = IntArray(surfaces)
}

/** Whether a layer is a filled decoration: a shape with a fill that shows, which is not the background. */
private fun Layer.Shape.isDecoration(): Boolean = visible && fill != null && slot != "background" && opacity > 0.0

/**
 * The regions (R6a) of [document], whose map is built only when asked for: bottom to top, the artboard's background,
 * the photograph's [window] with its mask, and every filled decoration. The picture rules build it once per built
 * document ([sliverMeasures]).
 */
internal fun regionMap(document: CreativeDocument, window: HeroWindow?, tokens: BrandTokens): List<Region> =
    regionsOf(
        surfacesOf(document, window, tokens),
        document.artboard.width.toDouble(),
        document.artboard.height.toDouble()
    )

private fun surfacesOf(document: CreativeDocument, window: HeroWindow?, tokens: BrandTokens): List<Surface> {
    val whole = Box(
        x = 0.0,
        y = 0.0,
        width = document.artboard.width.toDouble(),
        height = document.artboard.height.toDouble()
    )
    val hero = document.layers.indexOfFirst { it is Layer.Image && it.slot in PICTURE_WINDOW_SLOTS && it.visible }

    return buildList {
        document.artboard.background?.let { ground ->
            val color = resolveColor(ground, tokens)
            val key = if (color.alpha == 255) color.rgb else ground
            val outline = Rectangle2D.Double(whole.x, whole.y, whole.width, whole.height)
            add(
                Surface(
                    name = "the background",
                    key = key,
                    outline = outline,
                    fill = null,
                    box = whole,
                    opacity = 1.0,
                    panel = false
                )
            )
        }

        document.layers.forEachIndexed { index, layer ->
            when {
                !layer.visible -> Unit
                layer is Layer.Shape && isMarkSlot(layer.slot) -> Unit
                index == hero && window != null -> {
                    val frame = window.window
                    val outline = window.mask ?: Rectangle2D.Double(frame.x, frame.y, frame.width, frame.height)
                    add(
                        Surface(
                            name = "the photograph",
                            key = layer,
                            outline = outline,
                            fill = null,
                            box = frame,
                            opacity = 1.0,
                            panel = false
                        )
                    )
                }
                layer is Layer.Shape && layer.fill != null && layer.opacity > 0.0 -> {
                    // Two fills of one flat color that are both opaque are one region, whatever layers they are: a
                    // slant in the background's color is part of the background.
                    val flat = flatColor(layer.fill, tokens)?.takeIf { layer.opacity >= 1.0 }
                    val name = if (layer.slot == "background") "the background" else nameOf(layer)
                    add(
                        Surface(
                            name = name,
                            key = flat?.rgb ?: layer,
                            outline = outlineOf(layer),
                            fill = layer.fill,
                            box = boxOf(layer),
                            opacity = layer.opacity,
                            panel = layer.slot != "background"
                        )
                    )
                }
            }
        }
    }
}

/**
 * The connected regions (four neighbors) of the map of [surfaces] over a [width] by [height] artboard, sampled with a
 * short side of [PICTURE_MAP_SIDE] points: each point belongs to the topmost surface that shows there, and two surfaces
 * with one key are one region where they touch. A region's thickness is twice the distance from its deepest point to
 * the nearest point outside it (the artboard's edge counts as outside), less half a point, as a share of the short
 * side: (2d - 0.5) points, half a point over the true width for an odd strip and half a point under for an even one; a
 * strip one sample wide reads 1.5 points (0.52% of a 288 point side).
 */
private fun regionsOf(surfaces: List<Surface>, width: Double, height: Double): List<Region> {
    if (surfaces.isEmpty())
        return emptyList()

    val scale = min(1.0, PICTURE_MAP_SIDE / min(width, height))
    val cols = max(1, (width * scale).roundToInt())
    val rows = max(1, (height * scale).roundToInt())
    val unit = (width / cols + height / rows) / 2
    val owner = IntArray(cols * rows) { cell ->
        val point = Point2D.Double((cell % cols + 0.5) * width / cols, (cell / cols + 0.5) * height / rows)
        surfaces.indexOfLast { it.paintsAt(point) }
    }
    val keys = surfaces.map { it.key }.distinct()
    val groupOf = IntArray(surfaces.size) { keys.indexOf(surfaces[it].key) }
    val group = { cell: Int -> if (owner[cell] == NO_REGION) NO_REGION else groupOf[owner[cell]] }
    val label = IntArray(cols * rows) { NO_REGION }
    val components = mutableListOf<Component>()
    val stack = IntArray(cols * rows)

    for (start in owner.indices) {
        if (label[start] != NO_REGION)
            continue

        val part = Component(surfaces.size, group(start))
        val id = components.size
        components += part
        var top = 0
        stack[top++] = start
        label[start] = id

        while (top > 0) {
            val cell = stack[--top]
            val x = cell % cols
            val y = cell / cols
            part.points++
            part.minX = min(part.minX, x)
            part.maxX = max(part.maxX, x)
            part.minY = min(part.minY, y)
            part.maxY = max(part.maxY, y)

            if (owner[cell] != NO_REGION)
                part.owned[owner[cell]]++

            val left = if (x > 0) cell - 1 else -1
            val right = if (x < cols - 1) cell + 1 else -1
            val above = if (y > 0) cell - cols else -1
            val below = if (y < rows - 1) cell + cols else -1

            for (next in listOf(left, right, above, below)) {
                if (next < 0 || label[next] != NO_REGION || group(next) != part.group)
                    continue

                label[next] = id
                stack[top++] = next
            }
        }
    }

    for (cell in owner.indices) {
        val right = if (cell % cols < cols - 1) cell + 1 else -1
        val below = if (cell / cols < rows - 1) cell + cols else -1

        for (next in listOf(right, below)) {
            if (next < 0 || label[next] == label[cell])
                continue

            if (owner[next] != NO_REGION)
                components[label[cell]].touching[owner[next]]++

            if (owner[cell] != NO_REGION)
                components[label[next]].touching[owner[cell]]++
        }
    }

    val short = min(width, height)

    return components
        .withIndex()
        .filter { (_, part) -> part.group != NO_REGION }
        .map { (id, part) ->
            val deepest = deepestPoint(label, cols, id, part)
            val own = part.owned.indices.maxByOrNull { part.owned[it] }!!
            val next = part.touching.indices
                .asSequence()
                .filter { part.touching[it] > 0 }
                .sortedByDescending { part.touching[it] }
                .distinctBy { surfaces[it].name }
                .take(2)
                .sorted()
                .toList()

            val panel = if (surfaces[own].panel) {
                surfaces[own].name
            } else {
                next.lastOrNull { surfaces[it].panel }?.let { surfaces[it].name }
            }

            Region(
                what = surfaces[own].name,
                points = part.points,
                share = part.points.toDouble() / (cols * rows),
                thickness = (2 * deepest - 0.5) * unit / short,
                rows = cellRange(part.minY, part.maxY, rows),
                columns = cellRange(part.minX, part.maxX, cols),
                between = next.map { surfaces[it].name },
                panel = panel,
                length = max(
                    (part.maxX - part.minX + 1) * GRID.toDouble() / cols,
                    (part.maxY - part.minY + 1) * GRID.toDouble() / rows
                )
            )
        }
}

/** The cells of the plan's grid that the sample points [first] to [last] of [count] lie in. */
private fun cellRange(first: Int, last: Int, count: Int): IntRange {
    val start = ((first + 0.5) * GRID / count).toInt()
    val end = ((last + 0.5) * GRID / count).toInt()

    return start..end
}

/** The distance, in points, from the deepest point of component [id] to the nearest point not in it. */
private fun deepestPoint(label: IntArray, cols: Int, id: Int, part: Component): Double {
    val w = part.maxX - part.minX + 3
    val h = part.maxY - part.minY + 3
    val inside = BooleanArray(w * h)

    for (y in part.minY..part.maxY)
        for (x in part.minX..part.maxX)
            inside[(y - part.minY + 1) * w + x - part.minX + 1] = label[y * cols + x] == id

    val squared = squaredDistances(inside, w, h)

    return sqrt(inside.indices.filter { inside[it] }.maxOf { squared[it] })
}

/**
 * The squared distance from each cell of a [w] by [h] grid to the nearest cell that is not [inside]: the exact
 * transform of Felzenszwalb and Huttenlocher, a pass down the columns and one along the rows.
 */
private fun squaredDistances(inside: BooleanArray, w: Int, h: Int): DoubleArray {
    val grid = DoubleArray(w * h) { if (inside[it]) FAR else 0.0 }
    val longest = max(w, h)
    val line = DoubleArray(longest)
    val out = DoubleArray(longest)
    val parabolas = IntArray(longest)
    val bounds = DoubleArray(longest + 1)

    for (x in 0 until w) {
        for (y in 0 until h)
            line[y] = grid[y * w + x]

        lowerEnvelope(line, h, out, parabolas, bounds)

        for (y in 0 until h)
            grid[y * w + x] = out[y]
    }

    for (y in 0 until h) {
        for (x in 0 until w)
            line[x] = grid[y * w + x]

        lowerEnvelope(line, w, out, parabolas, bounds)

        for (x in 0 until w)
            grid[y * w + x] = out[x]
    }

    return grid
}

/**
 * The lower envelope of the parabolas rooted at each of the [n] values of [f]: into [out], the least of f(p) + (q - p)
 * squared over p for each q.
 */
private fun lowerEnvelope(f: DoubleArray, n: Int, out: DoubleArray, parabolas: IntArray, bounds: DoubleArray) {
    fun crossing(q: Int, p: Int) = ((f[q] + q.toDouble() * q) - (f[p] + p.toDouble() * p)) / (2.0 * q - 2.0 * p)

    var k = 0
    parabolas[0] = 0
    bounds[0] = -FAR
    bounds[1] = FAR

    for (q in 1 until n) {
        var s = crossing(q, parabolas[k])

        while (s <= bounds[k]) {
            k--
            s = crossing(q, parabolas[k])
        }

        k++
        parabolas[k] = q
        bounds[k] = s
        bounds[k + 1] = FAR
    }

    k = 0

    for (q in 0 until n) {
        while (bounds[k + 1] < q)
            k++

        val p = parabolas[k]
        out[q] = (q - p).toDouble() * (q - p) + f[p]
    }
}

/**
 * For each filled decoration of [document] that can be a stub (R6c), how much of it lies on the artboard, and how many
 * edges of the artboard it passes. A stub can only be a shape whose cut-off part reads as a leftover: a rotated
 * rectangle or a polygon (a slant, a band, a corner, a triangle); an upright rectangle (square or rounded corners, any
 * fill, a fade too) cut by the edge is still a rectangle, and an ellipse (the plan's circle and ellipse) or an arch cut
 * by the edge is a device designers use on purpose, so none of these is measured.
 */
internal fun cutMeasures(document: CreativeDocument, shape: AspectClass, where: String): List<CutMeasure> {
    val artboard = Rectangle2D.Double(0.0, 0.0, document.artboard.width.toDouble(), document.artboard.height.toDouble())

    return document.layers
        .filterIsInstance<Layer.Shape>()
        .filter {
            it.isDecoration() &&
                it.shape != ShapeKind.ELLIPSE &&
                it.shape != ShapeKind.ARCH &&
                !(it.shape == ShapeKind.RECT && it.rotation == 0.0)
        }
        .map { layer ->
            val outline = outlineOf(layer)
            val bounds = outline.bounds2D
            val total = areaOf(outline)

            val on = if (artboard.contains(bounds)) {
                total
            } else {
                areaOf(ShapeArea(outline).apply { intersect(ShapeArea(artboard)) })
            }

            val offLeft = bounds.minX < -0.5
            val offRight = bounds.maxX > artboard.width + 0.5
            val offTop = bounds.minY < -0.5
            val offBottom = bounds.maxY > artboard.height + 0.5
            val edges = listOf(offLeft, offRight, offTop, offBottom).count { it }
            val share = if (total <= 0.0) 1.0 else min(1.0, on / total)

            CutMeasure(
                shape = shape,
                where = where,
                name = nameOf(layer),
                share = basisPoints(share) / 1e4,
                edges = edges,
                visible = on / (artboard.width * artboard.height) >= PICTURE_MIN_STUB_AREA
            )
        }
}

/**
 * The finding of R6c for each shape: the stub ([isStub]) with the least of itself on the artboard in the shape's sizes
 * (the first size of a tie).
 */
internal fun cutFindings(measures: List<CutMeasure>): List<Finding> =
    measures.groupBy { it.shape }.mapNotNull { (shape, cuts) ->
        val stubs = cuts.filter { it.isStub() }
        val least = stubs.minWithOrNull(compareBy { it.percentOn }) ?: return@mapNotNull null

        Finding(
            kind = Kind.STUB,
            shape = shape,
            label = null,
            sentence = "${shape.word} ${least.name} (${least.where}): only ${least.percentOn}% of it is on the artboard; keep an angular shape inside the artboard: slide it in or shrink it until three quarters of it is on the artboard; leave it out only as a last resort"
        )
    }

/**
 * The area enclosed by [shape]: the shoelace sum over its outline, flattened; a hole winds the other way and takes its
 * area off.
 */
private fun areaOf(shape: Shape): Double {
    val iterator = shape.getPathIterator(null, 0.01)
    val c = DoubleArray(6)
    var sum = 0.0
    var startX = 0.0
    var startY = 0.0
    var lastX = 0.0
    var lastY = 0.0

    while (!iterator.isDone) {
        when (iterator.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> {
                sum += lastX * startY - startX * lastY
                startX = c[0]
                startY = c[1]
                lastX = startX
                lastY = startY
            }
            PathIterator.SEG_LINETO -> {
                sum += lastX * c[1] - c[0] * lastY
                lastX = c[0]
                lastY = c[1]
            }
            PathIterator.SEG_CLOSE -> {
                sum += lastX * startY - startX * lastY
                lastX = startX
                lastY = startY
            }
        }

        iterator.next()
    }

    sum += lastX * startY - startX * lastY

    return abs(sum) / 2
}
