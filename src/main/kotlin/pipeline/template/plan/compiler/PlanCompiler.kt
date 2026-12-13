package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BannerPicture
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.decorShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isDecor
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.direct.law.headlineTiltsIn
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.loudStyles
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.onGroundSide
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json

/**
 * The least share of its width the picture of a compiled strip, and of a compiled wide banner, is asked to take
 * (BannerShare.kt).
 */
private const val STRIP_PICTURE_SHARE = 0.25
private const val WIDE_PICTURE_SHARE = 0.30

/** The order every list of a compiled template is written in, so that the same plan always gives the same bytes. */
private val templateWriter = Json {
    prettyPrint = true
    encodeDefaults = true
}

/**
 * A compiled template as JSON text in the format of the built-in template files; the same plan and id always give the
 * same text.
 */
fun encodeTemplate(template: Template): String = templateWriter.encodeToString(Template.serializer(), template)

/** The width of a ring's line: the width of the orbit ring of the Orbit family. */
internal const val RING_WIDTH = "0.012u"

/** The width of the outline of a picture window: the width of the outline of the Arch family's window. */
internal const val OUTLINE_WIDTH = "0.006u"

/** The width of the border of a framed picture window. */
internal const val FRAME_WIDTH = "0.016u + 2px"

internal class Refusal(val sentence: String) : Exception(sentence)

/**
 * Check 9: turns a plan that passed [checkPlan] into a template of the format the four built-in families use, or says
 * why it cannot. A pure function: the same [plan] and [id] give the same template, bit for bit. The numbers taken from the plan
 * are whole numbers of twelfths and fixed words, and, for the story of a plan the studio stored, three decimals that the rules hold to
 * their ranges (the crop's two anchor fractions and the logo scale: PlanStory.kt), so every other length written is one this file
 * chose. [id] must be a template id (lowercase letters and digits joined by single hyphens). A plan that was not
 * checked may be refused here with the sentence the check would have given, and a plan that was never going to compile
 * is refused with a sentence rather than an exception.
 */
fun compilePlan(plan: LayoutPlan, id: String): PlanResult<Template> {
    val family = plan.type.name.lowercase()
    val base = builtInTemplate(family) ?: return PlanResult.Refused(listOf("compile: there is no built-in family \"$family\" to build on"))

    val template = try {
        val layouts = AspectClass.entries.associateWith { shape ->
            val layout = plan.layouts[shape]
            val baseLayout = base.layouts.getValue(shape)

            val designed = if (layout == null) {
                val share = if (shape == AspectClass.STRIP) STRIP_PICTURE_SHARE else WIDE_PICTURE_SHARE
                val drawn = bannerLayout(
                    base = baseLayout,
                    landscape = plan.layouts.landscape,
                    devices = plan.banners.devicesOf(shape),
                    shape = shape,
                    line = lineWidth(plan.typeSet),
                    angle = plan.angle
                )
                // A directed design's button has its own corners at every size: the family's banner, which the strip and the wide sizes fall back to, takes them too.
                val cornered = if (plan.direction != null) drawn.withButtonCorners(plan.layouts.landscape.button) else drawn
                val toned = cornered.inToneOf(plan.layouts.landscape)

                toned.copy(bannerPicture = BannerPicture(share))
            } else {
                compileShape(
                    shape = shape,
                    layout = layout,
                    base = baseLayout.withStylesFrom(base.layouts.getValue(AspectClass.WIDE)),
                    type = plan.type,
                    typeSet = plan.typeSet,
                    angle = plan.angle
                )
            }

            plan.anchored(plan.styled(designed, shape), shape)
        }

        Template(
            id = id,
            name = plan.name,
            description = plan.idea.ifBlank { "A layout made from a plan on the ${base.name} family." },
            categories = base.categories,
            layouts = layouts,
            virtualFrame = true,
            story = compiledStory(plan, base),
            directed = plan.direction != null,
            productBreaksOut = plan.direction?.let { it.arrangement == Arrangement.SPLIT && it.style in loudStyles } == true
        )
    } catch (e: Refusal) {
        return PlanResult.Refused(listOf(e.sentence))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return PlanResult.Refused(
            listOf("compile: the plan could not be turned into a template (${e.message ?: e::class.simpleName})")
        )
    }

    val problems = templateProblems(template)

    return if (problems.isEmpty()) PlanResult.Ok(template) else PlanResult.Refused(problems.map { "compile: $it" })
}

/** [layout], compiled for [shape], in the plan's type set and with its headline accent. */
internal fun LayoutPlan.styled(layout: ClassLayout, shape: AspectClass): ClassLayout {
    val accented = withHeadlineAccent(withTypeSet(layout, typeSet, shape), headlineAccent, direction?.type?.accentFace ?: AccentFace.SAME)

    // Only a loud style tilts: the direction of a quiet style that wrote "tilted" is compiled level, and the laws say so in the notes (typeNotes).
    val tilt = direction?.takeIf { it.style in loudStyles }?.type?.tilt ?: HeadlineTilt.LEVEL

    return withHeadlineTilt(accented, headlineTiltsIn(shape, tilt))
}

internal fun compileShape(
    shape: AspectClass,
    layout: ShapeLayout,
    base: ClassLayout,
    type: PlanType,
    typeSet: TypeSet,
    angle: Int
): ClassLayout {
    val where = shape.word
    val textOn = underColor(
        where = where,
        what = "text area",
        layout = layout,
        area = layout.text.area
    )
    val legalOn = underColor(
        where = where,
        what = "legal area",
        layout = layout,
        area = layout.legal.area
    )

    val buttonArea = layout.button.area

    val buttonOn = if (buttonArea == null) {
        textOn
    } else {
        val buttonLayout = if (layout.button.straddle) layout.onGroundSide() else layout

        underColor(
            where = where,
            what = "button area",
            layout = buttonLayout,
            area = buttonArea
        )
    }

    if (buttonOn.name == layout.button.color.name) {
        val colorName = layout.button.color.name.lowercase()
        throw Refusal("$where button: its color, $colorName, is the color it sits on; use the other color")
    }

    val main = StackSpec(
        id = "main",
        box = paddedBox(layout.text.area, areaInsets(layout, layout.text.area)),
        align = layout.text.align.toHAlign(),
        valign = layout.text.valign.toVAlign(),
        items = listOf(
            eyebrowItem(
                where = where,
                base = base,
                text = layout.text,
                on = textOn
            ),
            headlineItem(
                where = where,
                base = base,
                text = layout.text,
                on = textOn
            ),
            textItem(
                where = where,
                base = base,
                slot = "subheadline",
                on = textOn
            )
        ) + if (buttonArea == null) listOf(buttonItem(where, base, layout.button)) else emptyList()
    )
    val stacks = buildList {
        add(main)

        if (buttonArea != null) {
            val buttonStack = StackSpec(
                id = "cta",
                box = paddedBox(buttonArea, areaInsets(layout, buttonArea)),
                align = layout.text.align.toHAlign(),
                valign = VAlign.MIDDLE,
                items = listOf(buttonItem(where, base, layout.button))
            )
            add(buttonStack)
        }

        val legalStack = StackSpec(
            id = "legal",
            box = paddedBox(layout.legal.area, areaInsets(layout, layout.legal.area)),
            align = layout.text.align.toHAlign(),
            valign = VAlign.BOTTOM,
            items = listOf(
                textItem(
                    where = where,
                    base = base,
                    slot = "legal",
                    on = legalOn
                )
            )
        )
        add(legalStack)
    }

    return ClassLayout(
        background = brand(layout.background),
        shapes = layout.panels.flatMapIndexed { i, panel ->
            if (panel.shape.isDecor)
                decorShapes(
                    number = i + 1,
                    panel = panel,
                    shape = shape,
                    layout = layout,
                    type = type,
                    line = lineWidth(typeSet),
                    angle = angle
                )
            else
                listOf(panelShape(i + 1, panel, lineWidth(typeSet)))
        },
        hero = layout.picture?.let { heroSpec(it, layout.background, outlineWidth(typeSet)) },
        logo = logoBox(base, layout.logo),
        stacks = stacks,
        badge = layout.badge?.let { badgeSpec(it, base) },
        dropOrder = listOf("badge", "subheadline", "eyebrow", "legal"),
        seam = seamSpec(shape, layout)
    )
}

private fun underColor(where: String, what: String, layout: ShapeLayout, area: Area): Role =
    when (val under = underArea(where, what, layout, area)) {
        is Under.Color -> under.role
        is Under.Problem -> throw Refusal(under.sentence)
    }

internal fun brand(role: Role) = "brand:${role.name.lowercase()}"

/**
 * The color of text on [role]: the brand's own text color for its primary and accent, its ink on its surface and the
 * reverse.
 */
internal fun textColorOn(role: Role): String = when (role) {
    Role.PRIMARY -> "brand:onPrimary"
    Role.ACCENT -> "brand:onAccent"
    Role.SURFACE -> "brand:ink"
    Role.INK -> "brand:surface"
    Role.SECONDARY -> throw Refusal("compile: text cannot sit on the secondary color")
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

// Numbers and lengths. A length is written only from whole twelfths or from a base family's own terms scaled by a fixed
// factor.

internal fun number(value: Double): String {
    val text = String.format(Locale.ROOT, "%.6f", value).trimEnd('0').trimEnd('.')
    return if (text.isEmpty() || text == "-0") "0" else text
}

private fun twelfths(count: Int, unit: String) = "${number(count / GRID.toDouble())}$unit"

internal fun box(area: Area, aspect: Double? = null) = BoxSpec(
    x = twelfths(area.x, "w"),
    y = twelfths(area.y, "h"),
    w = twelfths(area.w, "w"),
    h = twelfths(area.h, "h"),
    aspect = aspect
)

internal fun lengthOf(terms: List<LengthTerm>): String = terms.withIndex().joinToString("") { (i, term) ->
    val unit = term.unit.name.lowercase()

    when {
        i == 0 -> "${number(term.value)}$unit"
        term.value < 0 -> " - ${number(-term.value)}$unit"
        else -> " + ${number(term.value)}$unit"
    }
}

/** [length] with every term multiplied by [factor]; a factor of 1 gives the text back unchanged. */
internal fun scaled(length: String, factor: Double): String {
    if (factor == 1.0)
        return length

    val terms = parseLength(length).terms.map { LengthTerm(it.value * factor, it.unit) }

    return lengthOf(terms)
}

/**
 * The box-relative points of a slantUp or slantDown: a rectangle whose top edge alone is slanted, by 0.18 of its height
 * (about a fifth), rising from left to right for slantUp and falling for slantDown; no other edge slants. Empty for
 * every other word.
 */
internal fun slantPoints(shape: PanelShape): List<Point> = when (shape) {
    PanelShape.SLANT_UP -> listOf(Point(0.0, 0.18), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
    PanelShape.SLANT_DOWN -> listOf(Point(0.0, 0.0), Point(1.0, 0.18), Point(1.0, 1.0), Point(0.0, 1.0))
    else -> emptyList()
}

internal fun panelShape(number: Int, panel: Panel, line: String): ShapeSpec {
    val kind = when (panel.shape) {
        PanelShape.RECT, PanelShape.ROUNDED -> ShapeKind.RECT
        PanelShape.ELLIPSE, PanelShape.CIRCLE, PanelShape.RING -> ShapeKind.ELLIPSE
        PanelShape.ARCH -> ShapeKind.ARCH
        PanelShape.SLANT_UP, PanelShape.SLANT_DOWN -> ShapeKind.POLYGON
        else -> error("a ${panel.shape.word} is compiled by decorShapes")
    }

    val points = slantPoints(panel.shape)

    // A circle and a ring are true circles: the engine shrinks their box to the largest square in the area, centered
    // (BoxSpec.aspect).
    val round = panel.shape == PanelShape.CIRCLE || panel.shape == PanelShape.RING
    val ring = panel.shape == PanelShape.RING

    return ShapeSpec(
        slot = "panel-$number",
        name = "Panel $number",
        shape = kind,
        box = box(panel.area, if (round) 1.0 else null),
        points = points,
        cornerRadius = if (panel.shape == PanelShape.ROUNDED) "0.03u" else null,
        fill = if (ring) null else FillSpec(color = brand(panel.color)),
        stroke = if (ring) StrokeSpec(brand(panel.color), line) else null,
        aboveHero = panel.overPicture,
        opacity = panel.opacity / 100.0
    )
}

/**
 * The color of a picture window's outline: the brand's primary, or its accent where the primary would not show against
 * the [background].
 */
internal fun outlineColor(background: Role): String {
    val role = if (background == Role.PRIMARY || background == Role.INK) Role.ACCENT else Role.PRIMARY

    return brand(role)
}

/** The tone a picture is drawn in: tinted takes the background color of its shape as its tint. */
internal fun toneOf(tone: PictureTone, background: Role): ImageTone = when (tone) {
    PictureTone.NONE -> ImageTone()
    PictureTone.MONO -> ImageTone(ToneMode.MONO)
    PictureTone.TINTED -> ImageTone(ToneMode.TINTED, brand(background))
    PictureTone.DEEP -> ImageTone(ToneMode.DEEP)
}

/**
 * This layout with its picture in the tone of the picture of [landscape], the plan's own wide layout, so that the wide
 * and strip sizes, which the family draws, are toned as the plan's other sizes are. The layout itself is returned when
 * the landscape keeps its colors or has no picture, so that a plan without a tone compiles to the bytes it always did.
 */
private fun ClassLayout.inToneOf(landscape: ShapeLayout): ClassLayout {
    val picture = landscape.picture ?: return this
    val hero = hero ?: return this

    if (picture.tone == PictureTone.NONE)
        return this

    return copy(hero = hero.copy(tone = toneOf(picture.tone, landscape.background)))
}
