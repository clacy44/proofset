package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bannerDecorShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MAX_LAYOUT_SHAPES
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.bannerMarkCount
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.shareOut
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerButton
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.FamilyDecor
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea

/**
 * The wide and strip shapes of a made design: the family's own layout for the shape, drawn in the colors of the plan's
 * landscape layout, so that the sizes of one design read as one system. The ground `T` is the color behind the
 * landscape's words (the color its text area sits on) and `K` is the color of its button, or the other of primary and
 * accent when that color is the ground. Everything the family draws on its own ground takes `T`; every other shape and
 * outline, the button and the picture's outline take `K`; all words take the text color of what they sit on. Nothing
 * here moves a box or changes a size, so a layout that fits today still fits. When `T` and `K` are the family's own
 * ground and button color, [base] itself is returned and the compiled bytes do not change. [devices], when the plan
 * has them for this banner [shape], are added on top of that (see [withDevices]); without them the result is exactly
 * what it always was. [angle] is the plan's angle in degrees.
 */
internal fun bannerLayout(
    base: ClassLayout,
    landscape: ShapeLayout,
    devices: BannerDevices? = null,
    shape: AspectClass = AspectClass.WIDE,
    line: String = RING_WIDTH,
    angle: Int = DIAGONAL_DEGREES
): ClassLayout {
    val drawn = familyBanner(base, landscape)
    return if (devices == null) drawn else withDevices(drawn, base, landscape, devices, shape, line, angle)
}

/** The devices of the banner shape [shape], or null when the plan has none for it. */
internal fun PlanBanners?.devicesOf(shape: AspectClass): BannerDevices? = when (shape) {
    AspectClass.WIDE -> this?.wide
    AspectClass.STRIP -> this?.strip
    else -> null
}

/** The family's own banner in the plan's colors: what [bannerLayout] draws when the plan adds no devices. */
private fun familyBanner(base: ClassLayout, landscape: ShapeLayout): ClassLayout {
    val under = underArea(
        where = "landscape",
        what = "text area",
        layout = landscape,
        area = landscape.text.area
    )
    val ground = (under as? Under.Color)?.role ?: return base

    // A button with an area of its own is checked only against what lies under that area (PlanRules.kt:242-246), so its
    // color may be the ground of the words.
    val button = offGround(landscape.button.color.toRole(), ground)
    val baseGround = roleOf(base.background) ?: return base
    val baseCta = base.stacks
        .flatMap { it.items }
        .firstNotNullOfOrNull { it.cta }
    val baseButton = baseCta?.let { roleOf(it.fill) } ?: return base

    if (ground == baseGround && button == baseButton)
        return base

    val onGround = textOn(ground) ?: return base
    val onButton = textOn(button) ?: return base

    val groundRef = brandOf(ground)
    val buttonRef = brandOf(button)
    val baseGroundRef = brandOf(baseGround)
    val color = { ref: String -> if (ref == baseGroundRef) groundRef else buttonRef }
    val stacks = base.stacks.map { stack ->
        stack.copy(items = stack.items.map { it.recolored(onGround, buttonRef, onButton) })
    }

    return base.copy(
        background = groundRef,
        shapes = base.shapes.map { shape -> shape.recolored(color) },
        hero = base.hero?.let { hero -> hero.copy(stroke = hero.stroke?.copy(color = buttonRef)) },
        stacks = stacks,
        badge = base.badge?.let { badge ->
            val badgeRole = offGround(landscape.badge?.color?.toRole() ?: button, ground)
            badge.recolored(badgeRole)
        }
    )
}

/**
 * [drawn], the family's banner in the plan's colors, with the plan's [devices] for the banner of [shape]: the family's
 * own accent decoration (a stripe, a sun and its halo; the shapes of the family's [base] that are not in its ground's
 * color) taken out when familyDecor is drop, the devices added after what is left, the look of the plan's button for
 * the landscape ([planCtaLook]) and the badge the devices ask for. No box of the words, the picture or the logo moves.
 * The engine leaves out a device that would meet the copy, the logo, the badge or the product when it builds the banner
 * (LayoutEngine.kt).
 */
private fun withDevices(
    drawn: ClassLayout,
    base: ClassLayout,
    landscape: ShapeLayout,
    devices: BannerDevices,
    shape: AspectClass,
    line: String,
    angle: Int
): ClassLayout {
    val groundColor = base.background

    val kept = if (devices.familyDecor == FamilyDecor.DROP) {
        val dropped = base.shapes
            .withIndex()
            .filter { (_, spec) -> (spec.fill?.color ?: spec.stroke?.color)?.let { it != groundColor } == true }
            .map { it.index }
            .toSet()
        drawn.shapes.filterIndexed { i, _ -> i !in dropped }
    } else {
        drawn.shapes
    }

    val plain = devices.panels.filter { !it.shape.isMark }.sumOf { if (it.shape == PanelShape.ARCS) 3 else 1 }
    val counts = devices.panels.filter { it.shape.isMark }.map { bannerMarkCount(it, shape, line, angle) }
    val shares = shareOut(counts, (MAX_LAYOUT_SHAPES - kept.size - plain).coerceAtLeast(0)).iterator()
    val added = devices.panels.flatMapIndexed { i, panel ->
        bannerDecorShapes(
            number = i + 1,
            panel = panel,
            shape = shape,
            angle = angle,
            line = line,
            marks = if (panel.shape.isMark) shares.next() else 0
        )
    }

    val stacks = if (devices.button == BannerButton.PLAN) {
        drawn.stacks.map { stack -> stack.copy(items = stack.items.map { it.withButtonOf(landscape.button) }) }
    } else {
        drawn.stacks
    }

    return drawn.copy(
        shapes = kept + added,
        stacks = stacks,
        badge = when (devices.badge) {
            BannerBadge.FAMILY -> drawn.badge
            BannerBadge.NONE -> null
            BannerBadge.PILL -> drawn.badge?.copy(
                box = BoxSpec(
                    x = "0.745w - 0.9h",
                    y = "0.66h",
                    w = "0.9h",
                    h = "0.3h"
                ),
                shape = BadgeShape.PILL,
                maxSize = "0.11h",
                rotation = 0.0,
                hug = true
            )
        }
    )
}

/**
 * [layout], a banner the family draws, with the corners of the plan's [button] on its buttons: a design's button has one shape at every size, the family's own banner at the strips and the wide sizes included. Only the corners
 * are taken (a pill stays as round as the button is high, a square stays square); the icon, the fill, the label color and the padding stay the banner's own.
 */
internal fun ClassLayout.withButtonCorners(button: Button): ClassLayout =
    copy(
        stacks = stacks.map { stack ->
            stack.copy(items = stack.items.map { item -> item.cta?.let { look -> item.copy(cta = look.copy(radius = planCtaLook(look, button).radius)) } ?: item })
        }
    )

/** This item with the look of [button] (corners and icon) on its button; every other item is returned as it is. */
private fun ItemSpec.withButtonOf(button: Button): ItemSpec = cta?.let { copy(cta = planCtaLook(it, button)) } ?: this

/** [wanted], or the other of primary and accent when [wanted] is the ground the words sit on. */
private fun offGround(wanted: Role, ground: Role): Role = when {
    wanted != ground -> wanted
    wanted == Role.PRIMARY -> Role.ACCENT
    else -> Role.PRIMARY
}

private fun ShapeSpec.recolored(color: (String) -> String) = copy(
    fill = fill?.let { FillSpec(color = it.color?.let(color), gradient = it.gradient?.recolored(color)) },
    stroke = stroke?.let { StrokeSpec(color(it.color), it.width) }
)

private fun Fill.Linear.recolored(color: (String) -> String) = copy(
    stops = stops.map { GradientStop(it.offset, color(it.color), it.opacity) }
)

private fun ItemSpec.recolored(onGround: String, buttonRef: String, onButton: String): ItemSpec {
    val button = cta ?: return copy(style = style.copy(color = onGround))

    return copy(style = style.copy(color = onButton), cta = button.copy(fill = buttonRef, textColor = onButton))
}

private fun BadgeSpec.recolored(role: Role): BadgeSpec {
    val onRole = textOn(role) ?: return this

    return copy(fill = brandOf(role), textColor = onRole)
}

private fun FillRole.toRole() = if (this == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT

private fun brandOf(role: Role) = "brand:${role.name.lowercase()}"

private fun roleOf(color: String): Role? = Role.entries.firstOrNull { brandOf(it) == color }

/**
 * The color of text on [role], as the compiler chooses it for a plan's own shapes; null for the secondary color,
 * which has none.
 */
private fun textOn(role: Role): String? = when (role) {
    Role.PRIMARY -> "brand:onPrimary"
    Role.ACCENT -> "brand:onAccent"
    Role.SURFACE -> "brand:ink"
    Role.INK -> "brand:surface"
    Role.SECONDARY -> null
}
