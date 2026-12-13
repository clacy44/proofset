package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.stackSlots

/**
 * This family layout with a style to copy for every slot of a layout a plan writes: the slots it lacks are taken from
 * [wide], the family's wide banner, which holds all five. The family's own strip draws a headline and a button and
 * nothing else, so a strip the plan writes (a headline, an eyebrow, a subheadline, a button and a legal line, of which
 * the engine's drop order leaves out what the height cannot hold) copies the wide banner's eyebrow, subheadline and legal
 * styles. The styles are only copied from: the stacks added here hold no box that is ever drawn. A layout that holds
 * every slot is returned as it is, so that the five shapes a plan has always written compile to the bytes they always did.
 */
internal fun ClassLayout.withStylesFrom(wide: ClassLayout): ClassLayout {
    val held = stacks.flatMap { it.items }.map { it.slot }.toSet()
    val lacking = stackSlots.filter { it !in held }

    if (lacking.isEmpty())
        return this

    val borrowed = wide.stacks
        .map { stack -> stack.copy(items = stack.items.filter { it.slot in lacking }) }
        .filter { it.items.isNotEmpty() }

    return copy(stacks = stacks + borrowed)
}
