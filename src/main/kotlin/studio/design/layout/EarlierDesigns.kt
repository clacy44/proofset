package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.cast.EarlierDesign
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.earlierDesignOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * The designs by the model that already carry an art direction for the campaign of [plan], newest first, each with its name
 * and the cell its stored direction has: the designs [saved] reads for the job (the up to twelve the likeness check reads;
 * the layout a revision starts from is left out), without a signature of any of them. Empty when the store cannot be read.
 * [lightRoles] are the roles whose color in the brand kit is light.
 */
internal suspend fun earlierDesigns(saved: SavedDesigns, plan: DesignPlan, lightRoles: Set<Role>): List<EarlierDesign> =
    saved.of(plan).mapNotNull { earlierDesignOf(it.accepted.plan, lightRoles) }
