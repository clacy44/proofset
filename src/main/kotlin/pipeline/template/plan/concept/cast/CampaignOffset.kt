package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style

/**
 * The stable offset of a campaign, from 0 to the number of styles less one: the hash of its id (a string's hash code is
 * defined by its characters, so it is the same in every run) modulo the number of styles the studio rotates over.
 */
fun campaignOffsetOf(campaignId: String): Int = campaignId.hashCode().mod(Style.entries.size)
