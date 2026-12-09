package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bandProblem
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isFade
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.MAX_BANNER_PANELS

/**
 * The refusals of the banner devices (PlanBanners): more than [MAX_BANNER_PANELS] panels in a shape, a fade, an area
 * outside [panelAreaLimits], an opacity outside [MIN_OPACITY] to [MAX_OPACITY] and a pill badge on a strip. Nothing
 * else refuses a plan: a device that would meet the words, the button, the logo, the badge or the product is left out
 * by the engine when the banner is built (LayoutEngine.kt), so a device never decides whether a plan passes.
 */
internal fun bannerProblems(plan: LayoutPlan): List<String> {
    val banners = plan.banners ?: return emptyList()

    return deviceProblems("wide", banners.wide) + deviceProblems("strip", banners.strip)
}

private fun deviceProblems(where: String, devices: BannerDevices?): List<String> = buildList {
    if (devices == null) return@buildList

    val at = "banners $where"
    val bannerShape = if (where == "wide") AspectClass.WIDE else AspectClass.STRIP
    if (devices.panels.size > MAX_BANNER_PANELS) {
        add("$at panels: has ${devices.panels.size}; use at most $MAX_BANNER_PANELS")
    }

    // A list of thousands is refused above and not walked: its first panels say enough.
    devices.panels.take(MAX_BANNER_PANELS).forEachIndexed { i, panel ->
        val number = i + 1
        if (panel.shape.isFade) {
            add(
                "$at panel $number: a ${panel.shape.word} is not allowed on a banner; use a band, a lean, " +
                    "an outline or a mark"
            )
        }
        bannerAreaProblems(at, number, panel.area)
        bandProblem(bannerShape, number, panel)?.let { add("$at $it") }
        if (panel.opacity !in MIN_OPACITY..MAX_OPACITY) {
            val size = if (panel.opacity < MIN_OPACITY) "small" else "large"
            add(
                "$at panel $number opacity: ${panel.opacity} is too $size; " +
                    "use a whole number from $MIN_OPACITY to $MAX_OPACITY"
            )
        }
    }

    if (where == "strip" && devices.badge == BannerBadge.PILL) {
        add("$at badge: a pill is for the wide banner; use family or none")
    }
}

private fun MutableList<String>.bannerAreaProblems(at: String, number: Int, area: Area) {
    val limits = panelAreaLimits
    val name = "$at panel $number"
    fun check(field: String, value: Int, range: Limits) {
        if (value !in range) {
            val size = if (value < range.min) "small" else "large"
            add("$name $field: $value is too $size; use a whole number from ${range.min} to ${range.max}")
        }
    }

    check("x", area.x, limits.x)
    check("y", area.y, limits.y)
    check("w", area.w, limits.w)
    check("h", area.h, limits.h)
    if (area.x !in limits.x || area.y !in limits.y || area.w !in limits.w || area.h !in limits.h) return

    val cols = minOf(area.x + area.w, GRID) - maxOf(area.x, 0)
    val rows = minOf(area.y + area.h, GRID) - maxOf(area.y, 0)
    if (cols < limits.visibleCols || rows < limits.visibleRows) {
        add(
            "$name: only ${cols.coerceAtLeast(0)} by ${rows.coerceAtLeast(0)} cells of it are on the artboard; " +
                "at least ${limits.visibleCols} by ${limits.visibleRows} must be"
        )
    }
}
