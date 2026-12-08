package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.math.ceil
import kotlin.math.floor

/** What rounding to a whole row forgives, in rows, so that a safe area ending on a row's edge does not take the next row. */
private const val ROW_TOLERANCE = 1e-6

/**
 * The rows of the twelve that a preset size with a safe area of its own covers: [coveredAtTop] rows from the top and [coveredAtBottom] rows
 * from the bottom lie wholly outside the safe area of [formatName], and the rows from [firstFree] to [lastFree] lie wholly inside it. The
 * row between the two at an edge is covered in part.
 */
internal class UnsafeBand(val formatName: String, val coveredAtTop: Int, val coveredAtBottom: Int, val firstFree: Int, val lastFree: Int)

/** The band of each shape that has a preset size with a safe area of its own (the vertical story), read off the preset sizes and not typed in. */
private val unsafeBands: Map<AspectClass, UnsafeBand> by lazy {
    buildMap {
        for (format in builtInFormats()) {
            val safe = format.safeArea ?: continue
            val shape = aspectClassOf(format)
            // The safe area begins [begins] rows from the top and ends [ends] rows from it.
            val begins = safe.top / format.height * GRID
            val ends = (format.height - safe.bottom) / format.height * GRID
            val found = UnsafeBand(
                format.name, floor(begins + ROW_TOLERANCE).toInt().coerceIn(0, GRID), GRID - ceil(ends - ROW_TOLERANCE).toInt().coerceIn(0, GRID),
                ceil(begins - ROW_TOLERANCE).toInt().coerceIn(0, GRID), floor(ends + ROW_TOLERANCE).toInt().coerceIn(0, GRID) - 1,
            )
            val known = get(shape)
            // Where two sizes of a shape give a band, the stricter one counts.
            put(shape, if (known == null) found else UnsafeBand(
                known.formatName, maxOf(found.coveredAtTop, known.coveredAtTop), maxOf(found.coveredAtBottom, known.coveredAtBottom),
                maxOf(found.firstFree, known.firstFree), minOf(found.lastFree, known.lastFree),
            ))
        }
    }
}

/** The band of [shape] (the rows its preset sizes cover whole), or null when none of its preset sizes has a safe area of its own. */
internal fun unsafeBand(shape: AspectClass): UnsafeBand? = unsafeBands[shape]

/**
 * Check 6, the safe area's part: the legal area, and a button's own area, may not lie wholly in the rows that a preset size of the shape
 * covers (the apps draw over the top and bottom of the vertical story); the engine keeps both inside the safe area, so there is nothing to
 * draw there. An area that reaches out of the band into a free row is left to the proof. The sentence says which rows are free.
 */
internal fun unsafeBandProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    val band = unsafeBand(shape) ?: return@buildList
    val named = buildList {
        add("legal area" to layout.legal.area)
        layout.button.area?.let { add("button area" to it) }
    }
    for ((what, area) in named) {
        val last = area.y + area.h - 1
        val inTop = last < band.coveredAtTop
        val inBottom = area.y >= GRID - band.coveredAtBottom
        if (!inTop && !inBottom) continue
        add(
            "$where $what: it lies in ${rows(area.y, last)}, which the apps cover on the ${band.formatName}, so nothing there can be drawn; " +
                "rows ${band.firstFree} to ${band.lastFree} are free, so keep it in them",
        )
    }
}

private fun rows(first: Int, last: Int) = if (first == last) "row $first" else "rows $first to $last"
