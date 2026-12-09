package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.math.abs
import kotlin.math.ln

private const val TIE = 1e-9

/**
 * The generated hero shape a format uses (C.9): of the shapes in [available], the one whose width over height is
 * nearest to [windowAspect], the hero window's own width over height, compared on a logarithmic scale so that 2:1 and
 * 1:2 are equally far from 1:1. A tie goes to the square. With one shape available (`--hero single`) it is that shape.
 */
fun heroShapeFor(windowAspect: Double, available: Set<AspectRatio>): AspectRatio {
    require(available.isNotEmpty()) { "there is no hero shape to choose from" }
    val target = ln(windowAspect)

    // The square is tried first and only a strictly nearer shape replaces the best so far, which is what makes ties go
    // to it.
    val order = listOf(AspectRatio.SQUARE) + AspectRatio.entries.filter { it != AspectRatio.SQUARE }

    var best: AspectRatio? = null
    var bestDistance = Double.MAX_VALUE

    for (shape in order.filter { it in available }) {
        val distance = abs(target - ln(shape.width.toDouble() / shape.height))

        // A shape replaces the best only when it is nearer by more than rounding, so two equally near shapes keep the
        // earlier one.
        if (distance < bestDistance - TIE) {
            best = shape
            bestDistance = distance
        }
    }

    return best!!
}

/**
 * The generated hero shape [format] uses with [template], chosen from [available]: the shape nearest the format's hero
 * window, or, when the template gives the format no hero window, the square when it is available and else the first
 * shape of [available]. The pipeline uses this both to decide which shapes a run needs and to pick the picture for each
 * creative, so the two agree.
 */
fun heroShapeForFormat(template: Template, format: Format, available: Set<AspectRatio>): AspectRatio {
    require(available.isNotEmpty()) { "there is no hero shape to choose from" }
    val window = heroWindowAspect(template, format)
    val fromWindow = window?.let { heroShapeFor(it, available) }

    return fromWindow ?: if (AspectRatio.SQUARE in available) AspectRatio.SQUARE else available.first()
}

/** The hero shapes that [formats] use with [template], out of [available], in the order the formats first use them. */
fun heroShapesNeeded(template: Template, formats: List<Format>, available: Set<AspectRatio>): Set<AspectRatio> =
    if (available.isEmpty()) {
        emptySet()
    } else {
        formats.mapTo(LinkedHashSet()) { heroShapeForFormat(template, it, available) }
    }
