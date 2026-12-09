package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.percent
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.max
import kotlin.math.min

/** The window masks the smallest window is worked out for, with the words a sentence calls them by. */
private enum class Frame(
    val phrase: String
) {

    NONE("no mask"),
    ARCH("an arch"),
    OVAL("an oval"),
    CIRCLE("a circle")
}

/**
 * A window of [cols] by [rows] cells in the middle of the artboard of every size in [formats] that has [shape], in the
 * form the fit reads, with the outline of [frame]: the cells are twelfths of each size's own width and height, so a
 * narrow size of the shape gets a narrow window, as the compiler lays it.
 */
private fun cellWindows(
    formats: List<Format>,
    shape: AspectClass,
    cols: Int,
    rows: Int,
    frame: Frame
): List<HeroWindow> =
    formats.filter { layoutClassOf(it) == shape }.map { format ->
        // The cells are twelfths of the size the layout is built at: the whole size, or the virtual frame of one with a
        // safe area of its own, set below the band the apps cover.
        val built = layoutFormatOf(format)
        val width = built.width.toDouble()
        val height = built.height.toDouble()

        // The measures read the window against the part of the artboard the layout is built for, which is the virtual
        // frame for a size with a safe area of its own.
        val shiftY = (format.safeArea?.top ?: 0.0).takeIf { built !== format } ?: 0.0
        val artboard = Box(x = 0.0, y = shiftY, width = width, height = height)
        val area = Box(
            x = (GRID - cols) / 2.0 * width / GRID,
            y = shiftY + (GRID - rows) / 2.0 * height / GRID,
            width = cols * width / GRID,
            height = rows * height / GRID
        )

        // A circle window is the largest square that fits in its area, in the middle of it, as the compiler lays it
        // (PlanCompiler.kt).
        val side = min(area.width, area.height)

        val window = if (frame == Frame.CIRCLE) {
            Box(
                x = area.x + (area.width - side) / 2,
                y = area.y + (area.height - side) / 2,
                width = side,
                height = side
            )
        } else {
            area
        }

        val kind = when (frame) {
            Frame.NONE -> null
            Frame.ARCH -> ShapeKind.ARCH
            Frame.OVAL, Frame.CIRCLE -> ShapeKind.ELLIPSE
        }

        HeroWindow(
            shape = shape,
            where = "${format.name} ${format.width}x${format.height}",
            window = window,
            artboard = artboard,
            mask = kind?.let { shapePath(kind = it, box = window, cornerRadius = 0.0, points = emptyList()) },
            maskWord = null,
            crop = Crop(),
            over = emptyList()
        )
    }

/** The size of a window in cells: [columns] by [rows]. */
private data class WindowCells(
    val columns: Int,
    val rows: Int
)

/**
 * The fewest cells, and then the smallest long side and the fewest columns, of a window with the outline of [frame] in
 * [shape] that the fit draws the product of [facts] in at the size floor ([sizeFloor]) or more, in every size of
 * [formats] that has [shape] at once (as the rules judge every size, the narrowest included): as columns by rows. The
 * window is taken in the middle of each artboard, clear of its edges, as the margin rule counts every edge of a window
 * that does not lie on the artboard's. Null when no window of up to [GRID] cells each way does.
 */
private fun smallestWindow(
    facts: PictureFacts,
    shape: AspectClass,
    frame: Frame,
    formats: List<Format>
): WindowCells? {
    val picture = listOf(LabeledFacts(label = "the product", asset = "", facts = facts))
    val floor = sizeFloor(shape)
    val windows = (2..GRID).flatMap { cols -> (2..GRID).map { rows -> WindowCells(cols, rows) } }
        .sortedWith(compareBy({ it.columns * it.rows }, { max(it.columns, it.rows) }, { it.columns }))

    return windows.firstOrNull { (cols, rows) ->
        val candidate = cellWindows(formats, shape, cols, rows, frame)
        val fit = bestFit(windows = candidate, pictures = picture, own = null, floor = floor)
        fit?.let { it.size >= floor - EPSILON } == true
    }
}

/**
 * One sentence for [shape]: the smallest window, in cells (width by height), that draws the pack shot's product at the
 * size floor in every size of [formats] that has [shape] once the studio has fitted zoom and focus, for each outline a
 * window may have (none, an arch, an oval, a circle), outlines with the same window together. Null for a scene and for
 * a product that no window of the shape draws at the floor.
 */
fun smallestWindowSentence(facts: PictureFacts, shape: AspectClass, formats: List<Format> = builtInFormats()): String? {
    if (!facts.measured)
        return null

    val found = Frame.entries.map { frame -> frame to smallestWindow(facts, shape, frame, formats) }
    val reached = found.mapNotNull { (frame, size) -> size?.let { frame to it } }

    if (reached.isEmpty())
        return null

    val groups = reached.groupBy({ (_, size) -> size }, { (frame, _) -> frame.phrase })

    val parts = if (groups.size == 1 && reached.size == Frame.entries.size) {
        listOf("${groups.keys.single().columns} by ${groups.keys.single().rows} with or without a mask")
    } else {
        groups.map { (size, phrases) -> "${size.columns} by ${size.rows} with ${phrases.joinToString(" or ")}" }
    }

    val list = if (parts.size == 1) parts.single() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    val missing = found.filter { (_, size) -> size == null }.joinToString(" or ") { (frame, _) -> frame.phrase }
    val ending = if (missing.isEmpty()) "." else "; no window with $missing reaches it."

    return "${shape.word}: the smallest window that draws the product at the least size of ${percent(sizeFloor(shape))}% of the artboard is, in cells (width by height), $list" + ending
}

/**
 * For a repair after a refusal at the picture stage: the smallest-window sentence of every shape that one of [problems]
 * names (each begins with its shape's word), for every pack shot among [pictures], worked out over every size of
 * [formats]; the sentence of a campaign with several pack shots begins with the name of the product it is about.
 */
fun smallestWindowSentences(
    pictures: List<LabeledFacts>,
    problems: List<String>,
    formats: List<Format> = builtInFormats()
): List<String> {
    val shapes = planShapes.filter { shape -> problems.any { it.startsWith(shape.word + " ") } }
    val packShots = pictures.filter { it.facts.measured }

    return packShots.flatMap { picture ->
        shapes.mapNotNull { shape ->
            val sentence = smallestWindowSentence(picture.facts, shape, formats)
            sentence?.let { if (packShots.size == 1) it else "${picture.label}: $it" }
        }
    }
}
