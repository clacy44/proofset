package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CtaStyleSpec
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TextBlock

private fun baseItem(where: String, base: ClassLayout, slot: String): ItemSpec {
    val found = base.stacks.flatMap { it.items }.firstOrNull { it.slot == slot }

    return found ?: throw Refusal("$where: the family has no \"$slot\" style in this shape to copy")
}

internal fun textItem(where: String, base: ClassLayout, slot: String, on: Role): ItemSpec =
    baseItem(where, base, slot).let { it.copy(style = it.style.copy(color = textColorOn(on))) }

internal fun eyebrowItem(
    where: String,
    base: ClassLayout,
    text: TextBlock,
    on: Role
): ItemSpec = baseItem(where, base, "eyebrow").let {
    val transform = if (text.eyebrow == EyebrowCase.UPPER) TextTransform.UPPERCASE else TextTransform.NONE
    it.copy(style = it.style.copy(color = textColorOn(on), transform = transform))
}

internal fun headlineItem(
    where: String,
    base: ClassLayout,
    text: TextBlock,
    on: Role
): ItemSpec = baseItem(where, base, "headline").let {
    // The size word scales the headline's minimum by [factor], and its maximum by the next step up: what a word's
    // ceiling was is the next word's, so that "regular" reaches what "large" did and "large" has room above it. The fit
    // walks the old sizes still (FitItem.headroom), so that a headline is never set smaller than the word used to
    // allow.
    val (factor, ceiling) = when (text.size) {
        HeadlineSize.SMALL -> 0.85 to 1.0
        HeadlineSize.REGULAR -> 1.0 to 1.15
        HeadlineSize.LARGE -> 1.15 to 1.30
    }

    it.copy(
        style = it.style.copy(
            color = textColorOn(on),
            maxSize = scaled(it.style.maxSize, ceiling),
            minSize = scaled(it.style.minSize, factor),
            headroom = ceiling / factor
        )
    )
}

internal fun buttonItem(where: String, base: ClassLayout, button: Button): ItemSpec {
    val item = baseItem(where, base, "cta")
    val spec = item.cta ?: throw Refusal("$where: the family's button has no style to copy")
    val fill = if (button.color == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT
    val label = textColorOn(fill)

    val radius = when (button.shape) {
        ButtonShape.PILL -> "pill"
        ButtonShape.ROUNDED -> "0.012u"
        ButtonShape.SQUARE -> "0px"
        ButtonShape.CIRCLE -> "circle"
    }

    val icon = when (button.icon) {
        ButtonIcon.ARROW -> CtaIcon.ARROW
        ButtonIcon.CHEVRON -> CtaIcon.CHEVRON
        ButtonIcon.NONE -> CtaIcon.NONE
    }

    return item.copy(
        style = item.style.copy(color = label),
        cta = CtaStyleSpec(
            fill = brand(fill),
            textColor = label,
            stroke = null,
            radius = radius,
            padX = spec.padX,
            padY = spec.padY,
            icon = icon
        )
    )
}

/**
 * The look the plan's [button] gives the button of a banner: [baseCta], the family's own button style there, with the
 * corner radius and the icon of the plan's button for the landscape. The fill, the label color and the padding stay
 * the banner's own. The same mapping as [buttonItem] makes for a shape of the plan, written out here so that this does
 * not touch it.
 */
internal fun planCtaLook(baseCta: CtaStyleSpec, button: Button): CtaStyleSpec {
    val radius = when (button.shape) {
        // A banner is too low for a button as wide as it is high, so the round button is the pill there.
        ButtonShape.PILL, ButtonShape.CIRCLE -> "pill"
        ButtonShape.ROUNDED -> "0.012u"
        ButtonShape.SQUARE -> "0px"
    }

    val icon = when (button.icon) {
        ButtonIcon.ARROW -> CtaIcon.ARROW
        ButtonIcon.CHEVRON -> CtaIcon.CHEVRON
        ButtonIcon.NONE -> CtaIcon.NONE
    }

    return baseCta.copy(radius = radius, icon = icon)
}
