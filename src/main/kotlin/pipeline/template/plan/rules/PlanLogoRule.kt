package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.layout.moveInside
import io.github.clacy44.creative.pipeline.template.plan.compiler.logoBox
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * What rounding to a whole cell forgives, in cells, so that a logo ending on a cell's edge does not take the next cell.
 */
private const val CELL_TOLERANCE = 1e-6

/**
 * Besides the presets of a shape, the sizes at both ends of it: the shape of a size is decided by its width over its
 * height.
 */
private val shapeEnds: Map<AspectClass, List<Pair<Int, Int>>> = mapOf(
    AspectClass.SKYSCRAPER to listOf(100 to 4096, 349 to 1000),
    AspectClass.TALL to listOf(350 to 1000, 649 to 1000),
    AspectClass.PORTRAIT to listOf(650 to 1000, 899 to 1000),
    AspectClass.SQUARE to listOf(900 to 1000, 1299 to 1000),
    AspectClass.LANDSCAPE to listOf(1300 to 1000, 2199 to 1000)
)

internal fun sizesOf(shape: AspectClass): List<Format> {
    val presets = builtInFormats().filter { layoutClassOf(it) == shape }
    val ends = shapeEnds.getValue(shape).map { (w, h) -> customFormat(w, h) }

    return presets + ends
}

/** The cells a logo of every family, shape, corner and size takes; see [logoCells]. */
private val logoRegions: Map<Triple<PlanType, AspectClass, PlanLogo>, Area> by lazy {
    buildMap {
        for (type in PlanType.entries) {
            for (shape in planShapes) {
                val base = builtInTemplate(type.name.lowercase())?.layouts?.get(shape) ?: continue
                val sizes = sizesOf(shape)

                for (place in LogoCorner.entries) {
                    for (size in LogoSize.entries) {
                        val logo = PlanLogo(place, size)
                        val spec = logoBox(base, logo)
                        var x0 = GRID
                        var x1 = 0
                        var y0 = GRID
                        var y1 = 0

                        for (format in sizes) {
                            val frame = frameOf(layoutFormatOf(format))

                            // The engine shrinks the box to the logo's own shape inside it, at the side of its corner,
                            // so the box holds every logo.
                            val box = moveInside(
                                box = frame.box(spec, aspect = null),
                                area = frame.safe,
                                aspect = null,
                                anchor = spec.anchor
                            )
                            x0 = min(x0, floor(box.x / frame.width * GRID + CELL_TOLERANCE).toInt())
                            x1 = max(x1, ceil((box.x + box.width) / frame.width * GRID - CELL_TOLERANCE).toInt())
                            y0 = min(y0, floor(box.y / frame.height * GRID + CELL_TOLERANCE).toInt())
                            y1 = max(y1, ceil((box.y + box.height) / frame.height * GRID - CELL_TOLERANCE).toInt())
                        }

                        val region = Area(
                            x = x0.coerceIn(0, GRID - 1),
                            y = y0.coerceIn(0, GRID - 1),
                            w = (x1 - x0).coerceIn(1, GRID),
                            h = (y1 - y0).coerceIn(1, GRID)
                        )
                        put(Triple(type, shape, logo), region)
                    }
                }
            }
        }
    }
}

/**
 * The cells of the artboard that the logo of [logo]'s corner and size can take in the shape [shape] of the family
 * [type]: the box the family gives the logo, moved into the safe area, over the presets of the shape and the sizes at
 * both ends of it, rounded out to whole cells. The engine sets the logo inside that box whatever its own shape is. Null
 * when the family has no such shape.
 */
internal fun logoCells(type: PlanType, shape: AspectClass, logo: PlanLogo): Area? =
    logoRegions[Triple(type, shape, logo)]

/**
 * The most columns and rows any family, corner and size [size] gives the logo in [shape]; what the instructions tell
 * the model.
 */
internal fun largestLogoCells(shape: AspectClass, size: LogoSize): Cells {
    val regions = logoRegions.filter { (key, _) ->
        val (_, keyShape, keyLogo) = key
        keyShape == shape && keyLogo.size == size
    }.values

    return Cells(regions.maxOf { it.w }, regions.maxOf { it.h })
}

private fun LogoCorner.sentenceWord() = name.lowercase().replace('_', ' ')

/**
 * Check 6, the logo's part: where the text area, or a button's own area, shares cells with the cells the logo takes at
 * its corner, the area must reach below the logo's last row. The engine sets a column that the logo overlaps sideways
 * under the logo, so a column whose last row is the logo's has no room left and the size fails. The legal area is not
 * held to it, because the engine leaves an optional legal line out and the proof says so when the brief requires one.
 */
internal fun logoProblems(
    where: String,
    type: PlanType,
    shape: AspectClass,
    layout: ShapeLayout
): List<String> = buildList {
    val region = logoCells(type, shape, layout.logo) ?: return@buildList

    val named = buildList {
        add("text area" to layout.text.area)
        layout.button.area?.let { add("button area" to it) }
    }

    for ((what, area) in named) {
        if (area.shares(region) && area.y + area.h <= region.y + region.h) {
            val corner = layout.logo.place.sentenceWord()
            val logoSize = layout.logo.size.name.lowercase()
            val lastColumn = region.x + region.w - 1
            val lastRow = region.y + region.h - 1
            add(
                "$where $what and logo: the logo reaches the last row of the area, " +
                    "so the words would have no room under it; " +
                    "the $corner logo at $logoSize size takes x ${region.x} to $lastColumn and y " +
                    "${region.y} to $lastRow; move the area off those cells or down past them, " +
                    "or move the logo"
            )
        }
    }
}
