package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.BadgeShape
import io.github.clacy44.creative.pipeline.document.CtaIcon
import io.github.clacy44.creative.pipeline.document.HAlign
import io.github.clacy44.creative.pipeline.document.Mask
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.TextTransform
import io.github.clacy44.creative.pipeline.document.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CtaStyleSpec
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json

/** The order every list of a compiled template is written in, so that the same plan always gives the same bytes. */
private val templateWriter = Json { prettyPrint = true; encodeDefaults = true }

/** A compiled template as JSON text in the format of the built-in template files; the same plan and id always give the same text. */
fun encodeTemplate(template: Template): String = templateWriter.encodeToString(Template.serializer(), template)

/** The width of a ring's line: the width of the orbit ring of the Orbit family. */
internal const val RING_WIDTH = "0.012u"

/** The width of the outline of a picture window: the width of the outline of the Arch family's window. */
internal const val OUTLINE_WIDTH = "0.006u"

/** The width of the border of a framed picture window. */
internal const val FRAME_WIDTH = "0.016u + 2px"

private class Refusal(val sentence: String) : Exception(sentence)

/**
 * Check 9: turns a plan that passed [checkPlan] into a template of the format the four built-in families use, or says why it cannot.
 * A pure function: the same [plan] and [id] give the same template, bit for bit. Nothing here takes a number from the plan that is not
 * a whole number of twelfths or a fixed word, so every length written is one this file chose. [id] must be a template id (lowercase letters
 * and digits joined by single hyphens). A plan that was not checked may be refused here with the sentence the check would have given,
 * and a plan that was never going to compile is refused with a sentence rather than an exception.
 */
fun compilePlan(plan: LayoutPlan, id: String): PlanResult<Template> {
    val base = builtInTemplate(plan.type.name.lowercase()) ?: return PlanRefused(listOf("compile: there is no built-in family \"${plan.type.name.lowercase()}\" to build on"))
    val template = try {
        val layouts = AspectClass.entries.associateWith { shape ->
            val layout = plan.layouts[shape]
            val baseLayout = base.layouts.getValue(shape)
            val designed = if (layout == null) bannerLayout(baseLayout, plan.layouts.landscape) else compileShape(shape, layout, baseLayout, plan.type, plan.typeSet)
            withHeadlineAccent(withTypeSet(designed, plan.typeSet, shape), plan.headlineAccent)
        }
        Template(id, plan.name, plan.idea.ifBlank { "A layout made from a plan on the ${base.name} family." }, base.categories, layouts)
    } catch (e: Refusal) {
        return PlanRefused(listOf(e.sentence))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return PlanRefused(listOf("compile: the plan could not be turned into a template (${e.message ?: e::class.simpleName})"))
    }
    val problems = templateProblems(template)
    return if (problems.isEmpty()) PlanOk(template) else PlanRefused(problems.map { "compile: $it" })
}

private fun compileShape(shape: AspectClass, layout: ShapeLayout, base: ClassLayout, type: PlanType, typeSet: TypeSet): ClassLayout {
    val where = shape.word
    val textOn = underColour(where, "text area", layout, layout.text.area)
    val legalOn = underColour(where, "legal area", layout, layout.legal.area)
    val buttonArea = layout.button.area
    val buttonOn = if (buttonArea == null) textOn else underColour(where, "button area", layout, buttonArea)
    if (buttonOn.name == layout.button.color.name) throw Refusal("$where button: its colour, ${layout.button.color.name.lowercase()}, is the colour it sits on; use the other colour")
    val main = StackSpec(
        "main", paddedBox(layout.text.area, areaInsets(layout, layout.text.area)), layout.text.align.toHAlign(), layout.text.valign.toVAlign(),
        listOf(
            eyebrowItem(where, base, layout.text, textOn),
            headlineItem(where, base, layout.text, textOn),
            textItem(where, base, "subheadline", textOn),
        ) + if (buttonArea == null) listOf(buttonItem(where, base, layout.button)) else emptyList(),
    )
    val stacks = buildList {
        add(main)
        if (buttonArea != null) add(StackSpec("cta", paddedBox(buttonArea, areaInsets(layout, buttonArea)), layout.text.align.toHAlign(), VAlign.MIDDLE, listOf(buttonItem(where, base, layout.button))))
        add(StackSpec("legal", paddedBox(layout.legal.area, areaInsets(layout, layout.legal.area)), layout.text.align.toHAlign(), VAlign.BOTTOM, listOf(textItem(where, base, "legal", legalOn))))
    }
    return ClassLayout(
        background = brand(layout.background),
        shapes = layout.panels.flatMapIndexed { i, panel ->
            if (panel.shape.isDecor) decorShapes(i + 1, panel, shape, layout, type, lineWidth(typeSet)) else listOf(panelShape(i + 1, panel, lineWidth(typeSet)))
        },
        hero = layout.picture?.let { heroSpec(it, layout.background, outlineWidth(typeSet)) },
        logo = logoBox(base, layout.logo),
        stacks = stacks,
        badge = layout.badge?.let { badgeSpec(it, base) },
        dropOrder = listOf("badge", "subheadline", "eyebrow", "legal"),
    )
}

private fun underColour(where: String, what: String, layout: ShapeLayout, area: Area): Role =
    when (val under = underArea(where, what, layout, area)) {
        is UnderColour -> under.role
        is UnderProblem -> throw Refusal(under.sentence)
    }

internal fun brand(role: Role) = "brand:${role.name.lowercase()}"

/** The colour of text on [role]: the brand's own text colour for its primary and accent, its ink on its surface and the reverse. */
private fun textColour(role: Role): String = when (role) {
    Role.PRIMARY -> "brand:onPrimary"
    Role.ACCENT -> "brand:onAccent"
    Role.SURFACE -> "brand:ink"
    Role.INK -> "brand:surface"
    Role.SECONDARY -> throw Refusal("compile: text cannot sit on the secondary colour")
}

private fun TextAlign.toHAlign() = when (this) {
    TextAlign.LEFT -> HAlign.LEFT
    TextAlign.CENTER -> HAlign.CENTER
    TextAlign.RIGHT -> HAlign.RIGHT
}

private fun TextValign.toVAlign() = when (this) {
    TextValign.TOP -> VAlign.TOP
    TextValign.MIDDLE -> VAlign.MIDDLE
    TextValign.BOTTOM -> VAlign.BOTTOM
}

// Numbers and lengths. A length is written only from whole twelfths or from a base family's own terms scaled by a fixed factor.

internal fun number(value: Double): String {
    val text = String.format(Locale.ROOT, "%.6f", value).trimEnd('0').trimEnd('.')
    return if (text.isEmpty() || text == "-0") "0" else text
}

private fun twelfths(count: Int, unit: String) = "${number(count / GRID.toDouble())}$unit"

internal fun box(area: Area, aspect: Double? = null) =
    BoxSpec(twelfths(area.x, "w"), twelfths(area.y, "h"), twelfths(area.w, "w"), twelfths(area.h, "h"), aspect)

internal fun lengthOf(terms: List<LengthTerm>): String = terms.withIndex().joinToString("") { (i, term) ->
    val unit = term.unit.name.lowercase()
    when {
        i == 0 -> "${number(term.value)}$unit"
        term.value < 0 -> " - ${number(-term.value)}$unit"
        else -> " + ${number(term.value)}$unit"
    }
}

/** [length] with every term multiplied by [factor]; a factor of 1 gives the text back unchanged. */
internal fun scaled(length: String, factor: Double): String =
    if (factor == 1.0) length else lengthOf(parseLength(length).terms.map { LengthTerm(it.value * factor, it.unit) })

private fun baseItem(where: String, base: ClassLayout, slot: String): ItemSpec =
    base.stacks.flatMap { it.items }.firstOrNull { it.slot == slot }
        ?: throw Refusal("$where: the family has no \"$slot\" style in this shape to copy")

private fun textItem(where: String, base: ClassLayout, slot: String, on: Role): ItemSpec =
    baseItem(where, base, slot).let { it.copy(style = it.style.copy(color = textColour(on))) }

private fun eyebrowItem(where: String, base: ClassLayout, text: TextBlock, on: Role): ItemSpec = baseItem(where, base, "eyebrow").let {
    val transform = if (text.eyebrow == EyebrowCase.UPPER) TextTransform.UPPERCASE else TextTransform.NONE
    it.copy(style = it.style.copy(color = textColour(on), transform = transform))
}

private fun headlineItem(where: String, base: ClassLayout, text: TextBlock, on: Role): ItemSpec = baseItem(where, base, "headline").let {
    val factor = when (text.size) {
        HeadlineSize.SMALL -> 0.85
        HeadlineSize.REGULAR -> 1.0
        HeadlineSize.LARGE -> 1.15
    }
    it.copy(style = it.style.copy(color = textColour(on), maxSize = scaled(it.style.maxSize, factor), minSize = scaled(it.style.minSize, factor)))
}

private fun buttonItem(where: String, base: ClassLayout, button: Button): ItemSpec {
    val item = baseItem(where, base, "cta")
    val spec = item.cta ?: throw Refusal("$where: the family's button has no style to copy")
    val fill = if (button.color == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT
    val label = textColour(fill)
    val radius = when (button.shape) {
        ButtonShape.PILL -> "pill"
        ButtonShape.ROUNDED -> "0.012u"
        ButtonShape.SQUARE -> "0px"
    }
    val icon = when (button.icon) {
        ButtonIcon.ARROW -> CtaIcon.ARROW
        ButtonIcon.CHEVRON -> CtaIcon.CHEVRON
        ButtonIcon.NONE -> CtaIcon.NONE
    }
    return item.copy(
        style = item.style.copy(color = label),
        cta = CtaStyleSpec(fill = brand(fill), textColor = label, stroke = null, radius = radius, padX = spec.padX, padY = spec.padY, icon = icon),
    )
}

/**
 * The box-relative points of a slantUp or slantDown: a rectangle whose top edge alone is slanted, by 0.18 of its height (about a fifth), rising from left to right for
 * slantUp and falling for slantDown; no other edge slants. Empty for every other word.
 */
internal fun slantPoints(shape: PanelShape): List<Point> = when (shape) {
    PanelShape.SLANT_UP -> listOf(Point(0.0, 0.18), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
    PanelShape.SLANT_DOWN -> listOf(Point(0.0, 0.0), Point(1.0, 0.18), Point(1.0, 1.0), Point(0.0, 1.0))
    else -> emptyList()
}

private fun panelShape(number: Int, panel: Panel, line: String): ShapeSpec {
    val kind = when (panel.shape) {
        PanelShape.RECT, PanelShape.ROUNDED -> ShapeKind.RECT
        PanelShape.ELLIPSE, PanelShape.CIRCLE, PanelShape.RING -> ShapeKind.ELLIPSE
        PanelShape.ARCH -> ShapeKind.ARCH
        PanelShape.SLANT_UP, PanelShape.SLANT_DOWN -> ShapeKind.POLYGON
        else -> error("a ${panel.shape.word} is compiled by decorShapes")
    }
    val points = slantPoints(panel.shape)
    // A circle and a ring are true circles: the engine shrinks their box to the largest square in the area, centred (BoxSpec.aspect).
    val round = panel.shape == PanelShape.CIRCLE || panel.shape == PanelShape.RING
    val ring = panel.shape == PanelShape.RING
    return ShapeSpec(
        slot = "panel-$number", name = "Panel $number", shape = kind, box = box(panel.area, if (round) 1.0 else null), points = points,
        cornerRadius = if (panel.shape == PanelShape.ROUNDED) "0.03u" else null,
        fill = if (ring) null else FillSpec(color = brand(panel.color)),
        stroke = if (ring) StrokeSpec(brand(panel.color), line) else null,
        aboveHero = panel.overPicture, opacity = panel.opacity / 100.0,
    )
}

/** The colour of a picture window's outline: the brand's primary, or its accent where the primary would not show against the [background]. */
private fun outlineColour(background: Role): String = brand(if (background == Role.PRIMARY || background == Role.INK) Role.ACCENT else Role.PRIMARY)

private fun heroSpec(picture: Picture, background: Role, outline: String): HeroSpec {
    val mask = when (picture.mask) {
        PictureMask.NONE, PictureMask.FRAMED -> null
        PictureMask.ELLIPSE -> Mask(ShapeKind.ELLIPSE)
        PictureMask.ARCH, PictureMask.ARCH_OUTLINED -> Mask(ShapeKind.ARCH)
        PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED -> Mask(ShapeKind.ELLIPSE)
    }
    val round = picture.mask == PictureMask.CIRCLE || picture.mask == PictureMask.CIRCLE_OUTLINED
    val outlined = picture.mask == PictureMask.ARCH_OUTLINED || picture.mask == PictureMask.CIRCLE_OUTLINED
    val (focusX, focusY) = when (picture.focus) {
        PictureFocus.CENTER -> 0.5 to 0.5
        PictureFocus.TOP -> 0.5 to 0.3
        PictureFocus.BOTTOM -> 0.5 to 0.7
        PictureFocus.LEFT -> 0.3 to 0.5
        PictureFocus.RIGHT -> 0.7 to 0.5
    }
    return HeroSpec(
        box(picture.area, if (round) 1.0 else null), mask, focusX, focusY, picture.zoom / 100.0,
        stroke = when {
            outlined -> StrokeSpec(outlineColour(background), outline)
            picture.mask == PictureMask.FRAMED -> StrokeSpec(brand(if (background == Role.SURFACE) Role.INK else Role.SURFACE), FRAME_WIDTH)
            else -> null
        },
    )
}

/**
 * The logo box: the base family's width and its height times 0.8, 1 or 1.25, set against the chosen corner of the artboard and anchored
 * there. The engine shrinks the box to the logo's own shape and moves it into the safe area.
 */
internal fun logoBox(base: ClassLayout, logo: PlanLogo): BoxSpec {
    val factor = when (logo.size) {
        LogoSize.SMALL -> 0.8
        LogoSize.REGULAR -> 1.0
        LogoSize.LARGE -> 1.25
    }
    val width = parseLength(base.logo.w).terms
    val height = parseLength(scaled(base.logo.h, factor)).terms
    // Where the box starts so that it ends at an edge, or is centred: the artboard's far edge (or its middle) less the box's own length.
    fun far(edge: LengthTerm, length: List<LengthTerm>, share: Double) = lengthOf(listOf(edge) + length.map { LengthTerm(-it.value * share, it.unit) })
    val x = when (logo.place) {
        LogoCorner.TOP_LEFT, LogoCorner.BOTTOM_LEFT -> "0w"
        LogoCorner.TOP, LogoCorner.BOTTOM -> far(LengthTerm(0.5, LengthUnit.W), width, 0.5)
        LogoCorner.TOP_RIGHT, LogoCorner.BOTTOM_RIGHT -> far(LengthTerm(1.0, LengthUnit.W), width, 1.0)
    }
    val y = when (logo.place) {
        LogoCorner.TOP_LEFT, LogoCorner.TOP, LogoCorner.TOP_RIGHT -> "0h"
        LogoCorner.BOTTOM_LEFT, LogoCorner.BOTTOM, LogoCorner.BOTTOM_RIGHT -> far(LengthTerm(1.0, LengthUnit.H), height, 1.0)
    }
    val anchor = when (logo.place) {
        LogoCorner.TOP_LEFT -> Anchor.TOP_LEFT
        LogoCorner.TOP -> Anchor.TOP
        LogoCorner.TOP_RIGHT -> Anchor.TOP_RIGHT
        LogoCorner.BOTTOM_LEFT -> Anchor.BOTTOM_LEFT
        LogoCorner.BOTTOM -> Anchor.BOTTOM
        LogoCorner.BOTTOM_RIGHT -> Anchor.BOTTOM_RIGHT
    }
    return BoxSpec(x, y, base.logo.w, lengthOf(height), anchor = anchor)
}

private fun badgeSpec(badge: Badge, base: ClassLayout): BadgeSpec {
    val shape = when (badge.shape) {
        BadgeStyle.CIRCLE -> BadgeShape.CIRCLE
        BadgeStyle.BURST -> BadgeShape.BURST
        BadgeStyle.PILL -> BadgeShape.PILL
        BadgeStyle.RIBBON -> BadgeShape.RIBBON
    }
    val round = badge.shape == BadgeStyle.CIRCLE || badge.shape == BadgeStyle.BURST
    val fill = if (badge.color == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT
    return BadgeSpec(
        box = box(badge.area, if (round) 1.0 else null), shape = shape, fill = brand(fill), textColor = textColour(fill),
        font = "brand:text", weight = 800, maxSize = base.badge?.maxSize ?: "0.045u", rotation = badge.tilt.toDouble(),
    )
}
