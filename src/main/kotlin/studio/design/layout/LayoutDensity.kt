package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.defaultDensityOf

/**
 * The setting that says what a directed candidate is asked in when the request names no density: absent, blank or any word
 * but "off" means the richest density its own style allows ([defaultDensityOf]); "off" means none, as a request asked before
 * the default (the replay of recorded answers, which were asked with none, sets it so that its counts stay comparable).
 */
const val LAYOUT_DEFAULT_DENSITY_SETTING = "LAYOUT_DEFAULT_DENSITY"

/** True when [word], the value of [LAYOUT_DEFAULT_DENSITY_SETTING], leaves the default on: anything but "off", in any case. */
fun defaultDensityOn(word: String?): Boolean = word?.trim()?.lowercase() != "off"

/**
 * The density a candidate of [style] is asked in: the [named] one when the request names it, else, with the default on
 * ([defaulted]), the richest [style] allows; null when the default is off.
 */
internal fun densityAskedOf(named: Density?, style: Style, defaulted: Boolean): Density? = named ?: defaultDensityOf(style).takeIf { defaulted }
