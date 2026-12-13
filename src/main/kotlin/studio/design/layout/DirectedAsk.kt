package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastPick
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.RequestCast
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.defaultDensityOf
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.concept.styleOfMotif
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.DirectionBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.cellPhrases
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directedSiblingLine
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.examplesFor
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.plainSiblingLine
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.directionNotes
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.awt.Color

/** The word that provenance, the layoutSaved event and the candidateStarted event carry for a design asked for as an art direction. */
internal const val DIRECTED_PATH = "directed"

/** The most candidates of a mixed job that are asked for an art direction. */
private const val MIXED_DIRECTED = 2

/**
 * What a candidate that is asked for an art direction is given: the [style] and the [density] the studio stamps on the
 * direction, the [cell] it is assigned on the five visible axes, the plan type its laws build on ([family]), the roles of
 * the brand that are light ([lightRoles]) and the words it is told ([brief]). [pick] is who chose the cell and why when the
 * request was cast ([RequestCast]); null when it was not. The [colors] are the brand kit's color of each role, which the laws read.
 */
internal class DirectedAsk(
    val style: Style?,
    val density: Density?,
    val cell: DirectionCell,
    val family: PlanType,
    val lightRoles: Set<Role>,
    val brief: DirectionBrief,
    val pick: CastPick? = null,
    val colors: Map<Role, Color> = emptyMap()
)

/**
 * The places, counting from 0, of the candidates of [plan] that are asked for an art direction: none for a plain job,
 * every candidate for a directed one (a concept's studio system is not carried there), and the first two candidates whose
 * concept carries no studio system for a mixed one. In a mixed job a concept with a system stays on the plain path,
 * because its system plan is already its art direction.
 */
private fun directedPlaces(plan: DesignPlan, concepts: List<PlanConcept>): List<Int> = when (plan.path) {
    LayoutPath.PLAIN -> emptyList()
    LayoutPath.MIXED -> concepts.indices.filter { concepts[it].system == null }.take(MIXED_DIRECTED)
    LayoutPath.DIRECTED -> concepts.indices.toList()
}

/**
 * What candidate [index] (from 1) of [plan] is asked for as an art direction, or null when it is asked for a plan: its
 * path says so, or it is a mixed job and its concept carries a system, or it is a revision. It takes from its concept only its family, and from
 * its place its cell, the style it is asked in (the request's, or one the cells rotate over that no plain candidate of the
 * request has), the density it is asked in (the request's, or with none the richest its own style allows, [defaultDensityOf]) and the
 * other candidates of the request it must differ from. When the request was cast ([cast]), the cells
 * are the cast's and not the studio's own.
 */
internal fun directedAskOf(
    plan: DesignPlan,
    concepts: List<PlanConcept>,
    index: Int,
    look: DesignLook,
    cast: RequestCast? = null
): DirectedAsk? {
    plan.source?.let { source -> return source.direction?.let { revisionAskOf(plan, source, it, look) } }

    val at = index - 1
    val places = directedPlaces(plan, concepts)

    if (at !in places)
        return null

    val tokens = plan.context.proof.tokens
    val lightRoles = lightRolesOf(tokens)
    val taken = concepts.filterIndexed { place, _ -> place !in places }.mapNotNull { it.motif?.let(::styleOfMotif) }.toSet()
    val located = look.labeled.firstOrNull()?.facts?.located == true
    val chosen = cast?.picks?.map { it.cell } ?: cellsFor(plan.count, plan.style, plan.density, plan.round, taken, lightRoles, plan.defaultDensity, !located)
    // One candidate of a cut-out campaign has a toned backdrop, whoever chose the cells: the model's cast and the studio's own alike.
    val cells = backdropCells(chosen, look.labeled.firstOrNull()?.facts?.kind, plan.tonedBackdrop, { style -> plan.density ?: defaultDensityOf(style).takeIf { plan.defaultDensity } }, lightRoles)
    val mine = cells.getOrNull(at) ?: return null
    val density = densityAskedOf(plan.density, mine.style, plan.defaultDensity)
    val siblings = concepts.indices.filter { it != at }.map { place ->
        if (place in places)
            directedSiblingLine(place + 1, cells[place].style, cells[place].cell)
        else
            plainSiblingLine(place + 1, concepts[place].family)
    }
    val brief = DirectionBrief(
        plan = plan.context.brief(
            concept = null,
            direction = plan.direction,
            number = index,
            of = plan.count,
            pictures = look.directionNotes()
        ),
        style = mine.style,
        density = density,
        cell = mine.cell,
        family = concepts[at].family,
        offered = plan.typeSets,
        siblings = siblings,
        examples = examplesFor(mine.cell, mine.style, lightRoles),
        lightRoles = lightRoles
    )

    return DirectedAsk(
        mine.style,
        density,
        mine.cell,
        concepts[at].family,
        lightRoles,
        brief,
        cast?.picks?.getOrNull(at),
        roleColorsOf(plan.context.proof.tokens)
    )
}

/**
 * What a revision of the design [source], which was expanded from the art direction [direction], is asked for: one
 * complete new direction, written from the direction as the studio stored it (without the style, the density and the
 * system, which the studio writes) and the person's words. It has the source's family, style and density and a cell that
 * assigns nothing, so no axis of it is checked.
 */
private fun revisionAskOf(plan: DesignPlan, source: LayoutPlan, direction: ArtDirection, look: DesignLook): DirectedAsk {
    val lightRoles = lightRolesOf(plan.context.proof.tokens)
    val stored = DirectedAnswer(source.name, source.idea, direction.copy(style = null, density = null, system = null))
    val brief = DirectionBrief(
        plan = plan.context.brief(concept = null, direction = plan.direction, pictures = look.directionNotes()),
        style = direction.style,
        density = direction.density,
        cell = DirectionCell(),
        family = source.type,
        offered = plan.typeSets,
        siblings = emptyList(),
        examples = emptyList(),
        revises = encodeDirected(stored),
        lightRoles = lightRoles
    )

    return DirectedAsk(
        direction.style,
        direction.density,
        DirectionCell(),
        source.type,
        lightRoles,
        brief,
        colors = roleColorsOf(plan.context.proof.tokens)
    )
}

/** The message of the candidateStarted event of candidate [index]: its style and the skeleton of its cell. */
internal fun DirectedAsk.startedSentence(index: Int): String {
    val parts = listOfNotNull(style?.directionWord(), cell.skeleton?.phrase)

    return "Layout $index is asked for an art direction: ${parts.joinToString(", ")}."
}

/** The word that the events and the provenance carry for who chose [pick]'s system: "model" or "studio". */
internal fun castWordOf(pick: CastPick): String = if (pick.byModel) "model" else "studio"

/**
 * The fields that only the candidateStarted event of a candidate asked for an art direction has: its path, the density it is
 * asked in (the request's or the richest its style allows) and its cell, and, when the request was cast, who chose the cell ("model" or "studio"), the model's reason and the studio's note.
 */
internal fun JsonObjectBuilder.putDirected(ask: DirectedAsk) {
    put("path", DIRECTED_PATH)
    ask.density?.let { put("density", it.directionWord()) }
    put("cell", buildJsonObject { cellPhrases(ask.cell).forEach { put(it.axis, it.phrase) } })
    ask.pick?.let { pick ->
        put("cast", castWordOf(pick))
        pick.reason?.let { put("reason", it) }
        pick.note?.let { put("note", it) }
    }
}
