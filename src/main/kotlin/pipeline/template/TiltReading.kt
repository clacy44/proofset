package io.github.clacy44.creative.pipeline.template

/** Whether the headline of this layout asks to be set at an angle ([TextStyleSpec.tilt]). */
internal fun ClassLayout.asksTilt(): Boolean = stacks.any { stack -> stack.items.any { it.slot == "headline" && it.style.tilt } }

/** This layout with its headline level: [this] itself when the headline does not ask for an angle. */
internal fun ClassLayout.levelHeadline(): ClassLayout {
    if (!asksTilt())
        return this

    return copy(stacks = stacks.map { stack -> stack.copy(items = stack.items.map { item -> item.copy(style = item.style.copy(tilt = false)) }) })
}

/** Whether the headline of any layout of this template, the story's included, asks to be set at an angle. */
internal fun Template.asksTilt(): Boolean = (layouts.values + listOfNotNull(story)).any { it.asksTilt() }
