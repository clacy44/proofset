package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.awt.Color

/** The color of each role of the brand's kit that the kit names: the laws read a rider's color from it, as the renderer will draw it. */
fun roleColorsOf(tokens: BrandTokens): Map<Role, Color> =
    Role.entries.mapNotNull { role -> hexOf(role, tokens)?.let { role to it } }.toMap()
