package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.contrastOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.groundClassOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.positionOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderFamiliesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.skeletonOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/** The most worked directions a candidate is shown. */
private const val MOST_EXAMPLES = 2

/** One reference direction on file under layouts/directions, with the style and the density it is the example of. */
private class ReferenceFile(
    val name: String,
    val style: Style,
    val density: Density
)

/** The four reference directions, in the order that breaks a tie: the navy field, the flash sale, the soft arc and the red cut. */
private val referenceFiles = listOf(
    ReferenceFile("ref-2-navy", Style.PHOTO_LED, Density.QUIET),
    ReferenceFile("ref-3-flash", Style.BOLD, Density.RICH),
    ReferenceFile("ref-4-curve", Style.ORGANIC, Density.BALANCED),
    ReferenceFile("ref-5-red", Style.GEOMETRIC, Density.RICH)
)

/** The reference as a worked direction: its answer with the style, the density and the system left out. */
private fun ReferenceFile.read(): WorkedDirection {
    val text = (WorkedDirection::class.java.getResourceAsStream("/layouts/directions/$name.json") ?: error("there is no reference direction $name"))
        .use { String(it.readAllBytes(), Charsets.UTF_8) }

    val answer = when (val result = decodeDirected(text)) {
        is PlanResult.Ok -> result.value
        is PlanResult.Refused -> error("the reference direction $name is no direction: ${result.problems}")
    }

    return WorkedDirection(style, density, answer.copy(direction = answer.direction.copy(style = null, density = null, system = null)))
}

private val workedDirections: List<WorkedDirection> by lazy { referenceFiles.map { it.read() } }

/** On how many of the axes that [cell] assigns [direction] differs from it. */
private fun differences(cell: DirectionCell, direction: ArtDirection, lightRoles: Set<Role>): Int = listOf(
    cell.skeleton?.let { it != skeletonOf(direction) },
    cell.riders?.let { it != riderFamiliesOf(direction) },
    cell.ground?.let { it != groundClassOf(direction, lightRoles) },
    cell.position?.let { it != positionOf(direction) },
    cell.contrast?.let { it != contrastOf(direction) }
).count { it == true }

/**
 * The worked directions a candidate is shown: the two reference directions whose style is not [style] that differ from
 * [cell] on the most of the axes it assigns, ties in the order of the references (navy, flash, curve, red). Each is its
 * answer with style, density and system left out, which is how the model writes them; [lightRoles] are the roles whose
 * brand color is light, for the ground axis. A request with no style excludes no reference.
 */
fun examplesFor(cell: DirectionCell, style: Style?, lightRoles: Set<Role>): List<WorkedDirection> = workedDirections
    .filter { it.style != style }
    .sortedByDescending { differences(cell, it.answer.direction, lightRoles) }
    .take(MOST_EXAMPLES)
