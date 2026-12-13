package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.ClassLayout

/**
 * [layout] with its headline asking to be set at an angle when [tilts] is true; [layout] itself, unchanged, when it is false. The
 * engine decides at every size whether the angle fits (the headline stays level where it does not).
 */
internal fun withHeadlineTilt(layout: ClassLayout, tilts: Boolean): ClassLayout {
    if (!tilts)
        return layout

    val stacks = layout.stacks.map { stack ->
        val items = stack.items.map { item -> if (item.slot == "headline") item.copy(style = item.style.copy(tilt = true)) else item }
        stack.copy(items = items)
    }

    return layout.copy(stacks = stacks)
}
