package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.GradientStop
import io.github.clacy44.creative.pipeline.document.LinearFill
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec

/**
 * The wide and strip shapes of a made design: the family's own layout for the shape, drawn in the colours of the plan's landscape layout, so that the
 * sizes of one design read as one system. The ground [T] is the colour behind the landscape's words (the colour its text area sits on) and [K] is the
 * colour of its button, or the other of primary and accent when that colour is the ground. Everything the family draws on its own ground takes [T];
 * every other shape and outline, the button and the picture's outline take [K]; all words take the text colour of what they sit on. Nothing here moves a box or changes a size, so a layout that fits today still fits.
 * When [T] and [K] are the family's own ground and button colour, [base] itself is returned and the compiled bytes do not change.
 */
internal fun bannerLayout(base: ClassLayout, landscape: ShapeLayout): ClassLayout {
    val ground = (underArea("landscape", "text area", landscape, landscape.text.area) as? UnderColour)?.role ?: return base
    // A button with an area of its own is checked only against what lies under that area (PlanRules.kt:242-246), so its colour may be the ground of the words.
    val button = offGround(landscape.button.color.toRole(), ground)
    val baseGround = roleOf(base.background) ?: return base
    val baseButton = base.stacks.flatMap { it.items }.firstNotNullOfOrNull { it.cta }?.let { roleOf(it.fill) } ?: return base
    if (ground == baseGround && button == baseButton) return base
    val onGround = textOn(ground) ?: return base
    val onButton = textOn(button) ?: return base
    val groundRef = brandOf(ground)
    val buttonRef = brandOf(button)
    val baseGroundRef = brandOf(baseGround)
    val colour = { ref: String -> if (ref == baseGroundRef) groundRef else buttonRef }
    return base.copy(
        background = groundRef,
        shapes = base.shapes.map { shape -> shape.recoloured(colour) },
        hero = base.hero?.let { hero -> hero.copy(stroke = hero.stroke?.copy(color = buttonRef)) },
        stacks = base.stacks.map { stack -> stack.copy(items = stack.items.map { it.recoloured(onGround, buttonRef, onButton) }) },
        badge = base.badge?.let { badge -> badge.recoloured(offGround(landscape.badge?.color?.toRole() ?: button, ground)) },
    )
}

/** [wanted], or the other of primary and accent when [wanted] is the ground the words sit on. */
private fun offGround(wanted: Role, ground: Role): Role = when {
    wanted != ground -> wanted
    wanted == Role.PRIMARY -> Role.ACCENT
    else -> Role.PRIMARY
}

private fun ShapeSpec.recoloured(colour: (String) -> String) = copy(
    fill = fill?.let { FillSpec(color = it.color?.let(colour), gradient = it.gradient?.let { gradient -> gradient.recoloured(colour) }) },
    stroke = stroke?.let { StrokeSpec(colour(it.color), it.width) },
)

private fun LinearFill.recoloured(colour: (String) -> String) = copy(stops = stops.map { GradientStop(it.offset, colour(it.color), it.opacity) })

private fun ItemSpec.recoloured(onGround: String, buttonRef: String, onButton: String): ItemSpec {
    val button = cta ?: return copy(style = style.copy(color = onGround))
    return copy(style = style.copy(color = onButton), cta = button.copy(fill = buttonRef, textColor = onButton))
}

private fun BadgeSpec.recoloured(role: Role): BadgeSpec = textOn(role)?.let { copy(fill = brandOf(role), textColor = it) } ?: this

private fun FillRole.toRole() = if (this == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT

private fun brandOf(role: Role) = "brand:${role.name.lowercase()}"

private fun roleOf(colour: String): Role? = Role.entries.firstOrNull { brandOf(it) == colour }

/** The colour of text on [role], as the compiler chooses it for a plan's own shapes; null for the secondary colour, which has none. */
private fun textOn(role: Role): String? = when (role) {
    Role.PRIMARY -> "brand:onPrimary"
    Role.ACCENT -> "brand:onAccent"
    Role.SURFACE -> "brand:ink"
    Role.INK -> "brand:surface"
    Role.SECONDARY -> null
}
