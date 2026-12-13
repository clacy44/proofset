package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.seam.SeamLine
import io.github.clacy44.creative.pipeline.template.layout.seam.Vec
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLines
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroAssetOf
import io.github.clacy44.creative.pipeline.template.plan.rules.ridesSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.abs
import kotlin.math.hypot

/** How far, in pixels, the center of a disc may lie from the seam as drawn and still stand on it. */
private const val ON_SEAM_TOLERANCE = 0.5

/** How far, in pixels, a point of the wedge may lie from the picture's edge and still be a point of its bleed and not of its seam. */
private const val EDGE_HUG = 1.5

/**
 * The step that mends a disc that does not stand on the seam: the button returns to the text column, so that the stack
 * lays it out. Its area is null and it no longer straddles the picture; it is a pill, because a circle needs an area of its
 * own (UnderRules.kt). Null when the shape asks for no disc.
 */
internal fun discRung(shape: AspectClass, layout: ShapeLayout): Rung? {
    if (!layout.ridesSeam())
        return null

    val column = layout.button.copy(area = null, straddle = false, shape = ButtonShape.PILL)
    val sentence = "${shape.word}: the button could not stand on the seam, so it returns to the end of the text column."

    return Rung(MendKind.DISC_TO_COLUMN, layout.copy(button = column), sentence)
}

/**
 * True when the shape [shape] of [accepted] asks for a disc on the seam and the built document stands the button on the
 * seam at none of the class's sizes that can be read: its center lies more than [ON_SEAM_TOLERANCE] pixels from the seam
 * as drawn (the wedge's own side, or the picture's edge when the seam is straight or has yielded to nothing). A size the
 * seam cannot be read at (no picture edge, the story's virtual frame, a build that fails) says nothing; false when none
 * can be read.
 */
internal fun discOffSeam(job: PictureJob, accepted: AcceptedPlan, shape: AspectClass): Boolean {
    val layout = accepted.plan.layouts[shape] ?: return false

    if (!layout.ridesSeam())
        return false

    val verdicts = job.sizesOf(accepted.template, shape).mapNotNull { standsOnSeam(job, accepted.template, it) }

    return verdicts.isNotEmpty() && verdicts.none { it }
}

/** Whether the button of [template] built at [format] stands on the seam; null when that cannot be read there. */
private fun standsOnSeam(job: PictureJob, template: Template, format: Format): Boolean? {
    if (template.virtualFrame && format.safeArea != null)
        return null

    val layout = template.layouts[layoutClassOf(template, format)] ?: return null
    val lines = seamLines(layout.seam, layout.hero, frameOf(format))

    if (lines.isEmpty())
        return null

    val content = job.content.copy(hero = heroAssetOf(job.content, job.pictures))
    val document = builtFor(template, format, content, job.tokens, job.fonts) ?: return null
    val button = document.layers.filterIsInstance<Layer.Cta>().firstOrNull { it.slot == "cta" && it.visible } ?: return null
    val center = Vec(button.x + button.width / 2, button.y + button.height / 2)

    return lines.flatMap { seamSegments(it, document) }.any { distance(center, it) <= ON_SEAM_TOLERANCE }
}

/** A straight piece of the seam as drawn, from [from] to [to]. */
private class Segment(
    val from: Vec,
    val to: Vec
)

/**
 * The pieces the seam of [line] is drawn in: the sides of its wedge's polygon that do not lie along the picture's edge
 * (the wedge's own bleed and the edge itself), or the edge when no wedge is drawn.
 */
private fun seamSegments(line: SeamLine, document: CreativeDocument): List<Segment> {
    val prefix = "seam-wedge-${line.edge.side.name.lowercase()}"
    val wedges = document.layers.filterIsInstance<Layer.Shape>().filter { it.slot?.startsWith(prefix) == true }

    if (wedges.isEmpty())
        return listOf(Segment(line.edge.start, line.edge.end))

    val alongEdge = { point: Vec -> abs((point - line.edge.start) dot line.edge.normal) <= EDGE_HUG }

    return wedges.flatMap { wedge ->
        val corners = wedge.points.map { Vec(wedge.x + it.x * wedge.width, wedge.y + it.y * wedge.height) }

        corners.indices
            .map { Segment(corners[it], corners[(it + 1) % corners.size]) }
            .filterNot { alongEdge(it.from) && alongEdge(it.to) }
    }
}

/** How far [point] lies from [segment]. */
private fun distance(point: Vec, segment: Segment): Double {
    val along = segment.to - segment.from
    val length = along dot along
    val t = if (length == 0.0) 0.0 else (((point - segment.from) dot along) / length).coerceIn(0.0, 1.0)
    val nearest = segment.from + along * t

    return hypot(point.x - nearest.x, point.y - nearest.y)
}
