package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.TextTransform
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.TextStyleSpec
import io.github.clacy44.creative.pipeline.template.parseLength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

// The type sets of the plan language (LayoutPlan.kt, TypeSet): six looks for the type of a whole plan. classic is the
// family's own type; the others restyle the eyebrow, the headline and the button in every size, and the weight of every
// line. script sets only the headline, in a face of its own.

/** The width of a hairline: used for every line of the sets that draw hairlines. */
internal const val HAIRLINE_WIDTH = "0.0025u + 1px"

/**
 * How a type set sets one slot: each field that is null leaves the family's own value, [scale] multiplies the largest
 * size only and [gap] adds that many units to the space before the slot (the accents of a capital reach above the line,
 * so the ink of a capital headline sits closer to the eyebrow above it than the family's mixed case does; the gaps of
 * the table are the smallest that kept the eyebrow clear of the headline in the words of the ten example and gallery
 * brands, with a margin). The gap is for a headline of 0.2u, the largest of the wide banner, and scales down with a
 * smaller headline, because the accent of a capital grows with the size of the headline. [font] is a registered family
 * name that replaces the family's own face for the slot; null keeps it.
 */
internal data class SlotType(
    val weight: Int? = null,
    val transform: TextTransform? = null,
    val tracking: Double? = null,
    val lineHeight: Double? = null,
    val scale: Double = 1.0,
    val gap: Double = 0.0,
    val font: String? = null
)

/** What a type set changes: the type of three slots, and whether every line it draws is a hairline. */
internal data class TypeSetStyle(
    val eyebrow: SlotType,
    val headline: SlotType,
    val button: SlotType,
    val hairlines: Boolean
)

/**
 * The line height of a headline of capitals: the least that keeps the accent of a capital clear of the line above
 * (Outfit, on the contact sheets: 1.0 and 1.02 touch, 1.05 clears).
 */
internal const val CAPITAL_LINE_HEIGHT = 1.05

/**
 * The styles of the sets beside classic (study A, section 2, for the first four); classic has none, because it changes
 * nothing. Every capital headline has the line height [CAPITAL_LINE_HEIGHT], where the study has 0.92 for poster, 1.05
 * for editorial and the family's 0.98 for the others: at less than that the accent of a capital (the I of DÍA) meets
 * the line above in Spanish, French and Swedish words (seen on the contact sheets).
 */
internal val typeSetStyles: Map<TypeSet, TypeSetStyle> = mapOf(
    TypeSet.POSTER to TypeSetStyle(
        eyebrow = SlotType(weight = 700, transform = TextTransform.UPPERCASE, tracking = 0.22),
        headline = SlotType(
            weight = 900,
            transform = TextTransform.UPPERCASE,
            tracking = -0.01,
            lineHeight = CAPITAL_LINE_HEIGHT,
            gap = 0.024
        ),
        button = SlotType(weight = 700),
        hairlines = false
    ),
    TypeSet.EDITORIAL to TypeSetStyle(
        eyebrow = SlotType(weight = 600, transform = TextTransform.UPPERCASE, tracking = 0.30),
        headline = SlotType(
            weight = 400,
            transform = TextTransform.UPPERCASE,
            tracking = 0.10,
            lineHeight = CAPITAL_LINE_HEIGHT,
            gap = 0.008
        ),
        button = SlotType(weight = 500),
        hairlines = true
    ),
    TypeSet.KICKER to TypeSetStyle(
        eyebrow = SlotType(weight = 400, transform = TextTransform.NONE, tracking = 0.0, scale = KICKER_EYEBROW_SCALE),
        headline = SlotType(
            weight = 900,
            transform = TextTransform.UPPERCASE,
            tracking = 0.005,
            lineHeight = CAPITAL_LINE_HEIGHT,
            gap = 0.02
        ),
        button = SlotType(),
        hairlines = true
    ),
    TypeSet.CAPS to TypeSetStyle(
        eyebrow = SlotType(weight = 600, transform = TextTransform.UPPERCASE, tracking = 0.24),
        headline = SlotType(
            weight = 800,
            transform = TextTransform.UPPERCASE,
            tracking = -0.01,
            lineHeight = CAPITAL_LINE_HEIGHT,
            gap = 0.016
        ),
        button = SlotType(),
        hairlines = true
    ),
    // The script face has no capitals worth setting and a small x-height: the headline stays in the case the copy has
    // and is larger than the family's, and it keeps the family's line height, so that the descenders of one line clear
    // the ascenders of the next.
    TypeSet.SCRIPT to TypeSetStyle(
        eyebrow = SlotType(),
        headline = SlotType(
            font = SCRIPT_FAMILY,
            weight = 400,
            transform = TextTransform.NONE,
            tracking = 0.0,
            scale = SCRIPT_HEADLINE_SCALE
        ),
        button = SlotType(),
        hairlines = false
    )
)

/**
 * How much larger than the family's headline a script headline is set, at most: it still shrinks to the family's own
 * minimum when the column is tight.
 */
private const val SCRIPT_HEADLINE_SCALE = 1.2

/**
 * How much larger than the family's eyebrow a kicker sets it, at most: it still shrinks to the family's own minimum
 * when the column is tight.
 */
private const val KICKER_EYEBROW_SCALE = 1.6

/**
 * A slot type with this one's weight and face alone, which leaves the family's case, spacing, line height and space
 * before the slot as they are: the strip is one or two lines high, where capitals and tracking would not keep 40
 * characters on the page, so its headline takes only the weight of the set. (The skyscraper's eyebrow is not cut down
 * this far: it keeps the set's weight and case but no tracking, because tracked capitals of a 15-letter eyebrow do not
 * fit the 106 px column at the 9 px floor; see [withType].)
 */
private fun SlotType.weightOnly() = SlotType(weight = weight, font = font)

/**
 * The factors a type set multiplies the family's sizes by in one shape: both the largest and the smallest size of the
 * headline, and of the eyebrow.
 */
internal data class SizeFactor(
    val headline: Double = 1.0,
    val eyebrow: Double = 1.0
)

/** No change of size. */
private val unchanged = SizeFactor()

/**
 * The size factor of each set in each shape, the one table the fit tests pin (PlanTypeSetFitTest,
 * BannerTypeSetFitTest). A set sets capitals and tracking, which widen words, so where the family's own sizes would not
 * keep the longest copy inside the smallest text area of a shape, the factor takes it down. A shape missing from a
 * set's map is not changed.
 */
internal val typeSetFactors: Map<TypeSet, Map<AspectClass, SizeFactor>> = mapOf(
    TypeSet.POSTER to emptyMap(),
    TypeSet.EDITORIAL to mapOf(AspectClass.SKYSCRAPER to SizeFactor(0.9, 0.9), AspectClass.SQUARE to SizeFactor(0.95, 0.95)),
    TypeSet.KICKER to emptyMap(),
    TypeSet.CAPS to emptyMap(),
    TypeSet.SCRIPT to emptyMap()
)

/**
 * How large this headline's largest size is against the wide banner's 0.2u, at most 1: the gaps of the table were
 * measured on the wide banner, and the accent of a capital grows with the headline. A size with no unit term in u
 * counts as the whole gap.
 */
private fun headlineShare(maxSize: String, headroom: Double): Double =
    (parseLength(maxSize).terms.filter { it.unit == LengthUnit.U }.sumOf { it.value } / headroom / WIDE_HEADLINE_U).coerceIn(0.0, 1.0).takeIf { it > 0.0 } ?: 1.0

/**
 * The largest headline of the families' wide banner, in u: the size the headline gaps of the table were measured at.
 */
private const val WIDE_HEADLINE_U = 0.2

/**
 * The width of every line a layout of this set draws in place of the family's [classic] width: a hairline, or [classic]
 * itself when the set keeps heavy lines.
 */
private fun TypeSetStyle.line(classic: String): String = if (hairlines) HAIRLINE_WIDTH else classic

/**
 * The width of a ring, an arc and a rule of [typeSet]: a hairline for the sets that draw them, the orbit ring's width
 * for the others.
 */
internal fun lineWidth(typeSet: TypeSet): String = typeSetStyles[typeSet]?.line(RING_WIDTH) ?: RING_WIDTH

/** The width of the outline of a picture window in [typeSet]. */
internal fun outlineWidth(typeSet: TypeSet): String = typeSetStyles[typeSet]?.line(OUTLINE_WIDTH) ?: OUTLINE_WIDTH

/**
 * [layout], a compiled shape or a banner layout of [shape], with the type of its eyebrow, headline and button and the
 * width of the lines it draws restyled as [typeSet] says; [layout] itself, the same object, for classic. [shape] picks
 * the size factors; without it the sizes keep the family's. The subheadline and the legal line are the family's in
 * every set. In the skyscraper the eyebrow keeps the set's weight and case but no tracking, because tracked capitals of
 * a 15-letter eyebrow do not fit the 106 px column at the 9 px floor. Apply it once to a layout: sizes and spaces
 * change each time. A line that is already a hairline is left as it is.
 */
internal fun withTypeSet(layout: ClassLayout, typeSet: TypeSet, shape: AspectClass? = null): ClassLayout {
    val style = typeSetStyles[typeSet] ?: return layout
    val factor = shape?.let { typeSetFactors[typeSet]?.get(it) } ?: unchanged
    return layout.copy(
        shapes = layout.shapes.map { it.withLines(style) },
        hero = layout.hero?.let { hero -> hero.copy(stroke = hero.stroke?.withWidth(OUTLINE_WIDTH, style.line(OUTLINE_WIDTH))) },
        stacks = layout.stacks.map { stack -> stack.copy(items = stack.items.map { it.withType(style, factor, shape) }) }
    )
}

/** [length] with [extra] units more: the same length back for none. */
private fun widened(length: String, extra: Double): String =
    if (extra == 0.0) length else lengthOf(parseLength(length).terms + LengthTerm(extra, LengthUnit.U))

/** This shape with its stroke, if it has one, drawn in the line width of [style]. */
private fun ShapeSpec.withLines(style: TypeSetStyle) = copy(
    stroke = stroke?.withWidth(RING_WIDTH, style.line(RING_WIDTH))
)

/**
 * This stroke with [to] as its width where its width is [from]; any other width is a line the set does not own and
 * stays.
 */
private fun StrokeSpec.withWidth(from: String, to: String) = if (width == from) copy(width = to) else this

/**
 * This item with the type of [style] for its slot (eyebrow, headline, button), sized by [factor] in [shape]; any other
 * slot is returned as it is.
 */
private fun ItemSpec.withType(style: TypeSetStyle, factor: SizeFactor, shape: AspectClass?): ItemSpec = when (slot) {
    "eyebrow" -> copy(style = this.style.restyled(if (shape == AspectClass.SKYSCRAPER) style.eyebrow.copy(tracking = 0.0) else style.eyebrow, factor.eyebrow))
    "headline" -> (if (shape == AspectClass.STRIP) style.headline.weightOnly() else style.headline).let { type ->
        copy(
            gapBefore = widened(gapBefore, type.gap * headlineShare(this.style.maxSize, this.style.headroom)),
            style = this.style.restyled(type, factor.headline)
        )
    }
    "cta" -> copy(style = this.style.restyled(style.button, 1.0))
    else -> this
}

/**
 * This text style with the face, weight, case, tracking and line height of [type] where it sets them, and both of its
 * sizes scaled by [factor] (the largest also by the scale of [type]).
 */
private fun TextStyleSpec.restyled(type: SlotType, factor: Double) = copy(
    font = type.font ?: font,
    weight = type.weight ?: weight,
    transform = type.transform ?: transform,
    letterSpacing = type.tracking ?: letterSpacing,
    lineHeight = type.lineHeight ?: lineHeight,
    maxSize = scaled(maxSize, factor * type.scale),
    minSize = scaled(minSize, factor)
)

/** [template] with every layout restyled as [typeSet] in its own shape; [template] itself for classic. */
internal fun typedTemplate(template: Template, typeSet: TypeSet): Template =
    if (typeSet == TypeSet.CLASSIC) template else template.copy(layouts = template.layouts.mapValues { (shape, layout) -> withTypeSet(layout, typeSet, shape) })

/** A problem sentence with its numbers taken out, so that the same fault found in two proofs reads the same. */
private fun faultOf(problem: String): String = problem.replace(Regex("-?[0-9]+(\\.[0-9]+)?"), "N")

/**
 * The type sets whose type fits the campaign's own words on the family's standard design [base]: the design is proved
 * in each set (every size, every language, the campaign's words and copy at the limits) and a set is kept when its
 * proof finds no fault that the proof of [base] in the family's own type does not already find: a fault the family has
 * in every set (a wide logo at the smallest size, say) is not the set's doing. Classic is always kept, as it is the
 * family's own type. This blocks the calling thread while the proofs run (one to two seconds with the proofs side by
 * side, measured on the gallery brands; a caller that is a coroutine uses provedTypeSets instead), so call it from a
 * worker thread, before the model is asked.
 */
fun fittingTypeSets(base: Template, campaign: ProofCampaign): List<TypeSet> = runBlocking { provedTypeSets(base, campaign) }

/**
 * The same as [fittingTypeSets], for a caller that is already a coroutine: the proofs run side by side and the answer
 * keeps the order of [TypeSet.entries].
 */
suspend fun provedTypeSets(base: Template, campaign: ProofCampaign): List<TypeSet> = coroutineScope {
    val own = async(Dispatchers.Default) { proveTemplate(base, campaign).problems.map(::faultOf).toSet() }
    val proofs = (TypeSet.entries - TypeSet.CLASSIC).associateWith { typeSet -> async(Dispatchers.Default) { proveTemplate(typedTemplate(base, typeSet), campaign) } }
    val familyFaults = own.await()
    TypeSet.entries.filter { typeSet ->
        typeSet == TypeSet.CLASSIC || proofs.getValue(typeSet).await().problems.all { faultOf(it) in familyFaults }
    }
}
