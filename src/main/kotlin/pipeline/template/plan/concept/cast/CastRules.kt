package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.defaultDensityOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * What a cast is checked against: the [count] of candidates, the [style] and [density] the person chose (null: any), the
 * [round] of the request, the roles of the brand that are [lightRoles], the designs [earlier] made for the campaign, the
 * [campaignId] that seeds the studio's own cast and whether a request that chose no density is cast for the richest density each style
 * allows ([defaulted]).
 */
class CastRules(
    val count: Int,
    val style: Style?,
    val density: Density?,
    val round: Int,
    val lightRoles: Set<Role>,
    val earlier: List<EarlierDesign> = emptyList(),
    val campaignId: String = "",
    val defaulted: Boolean = true,
    val toned: Boolean = true,
    val cutOut: Boolean = false
) {

    /**
     * The round that the studio's own cast is made in: the request's round and a stable offset of the campaign, so that
     * two campaigns' casts by the studio are not the same systems in the same order.
     */
    val studioRound: Int get() = round + campaignOffsetOf(campaignId)

    /** The density a candidate of [style] is asked in: the one the person chose, else (when [defaulted]) the richest [style] allows. */
    fun densityFor(style: Style): Density? = density ?: defaultDensityOf(style).takeIf { defaulted }
}
