package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.LIGHT_ROLES
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief

/**
 * What a candidate that is asked for an art direction is told, besides the standing instructions. [plan] is the
 * campaign (its brand, message, products, formats, the person's direction and which candidate this is: [PlanBrief.number]
 * of [PlanBrief.of]), and its [PlanBrief.pictures] hold only what the direction prompt tells of a photograph, the kind
 * and the fit sentences, one line each, for the studio's window guides speak in cells. [style] and [density] are the
 * request's, or null for none, and [cell] is this candidate's assignment on the five visible axes. [family] is the
 * plan type the laws build on. [offered] are the type sets the campaign offers. [siblings] are the lines that name the
 * other candidates of the request, each as [directedSiblingLine] or [plainSiblingLine] write it. [examples] are the
 * worked directions ([examplesFor]). [revises] is the direction of the layout the person wants changed, as the studio
 * stored it: with it the text holds that direction, asks for one complete new direction and has no cell, no sibling
 * and no worked direction. [lightRoles] are the roles whose brand color is light, which the ground axis of the cell
 * reads.
 */
class DirectionBrief(
    val plan: PlanBrief,
    val style: Style?,
    val density: Density?,
    val cell: DirectionCell,
    val family: PlanType,
    val offered: List<TypeSet>,
    val siblings: List<String>,
    val examples: List<WorkedDirection>,
    val revises: String? = null,
    val lightRoles: Set<Role> = LIGHT_ROLES
)
