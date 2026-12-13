package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.text.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.render.text.SCRIPT_HEADLINE_SCALE
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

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
        eyebrow = SlotType(
            weight = 400,
            transform = TextTransform.NONE,
            tracking = 0.0,
            scale = KICKER_EYEBROW_SCALE
        ),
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
 * How much larger than the family's eyebrow a kicker sets it, at most: it still shrinks to the family's own minimum
 * when the column is tight.
 */
private const val KICKER_EYEBROW_SCALE = 1.6

/**
 * A slot type with this one's face, weight, case, line height and space before the slot, and the family's own tracking and scale: a size
 * set reads as one design, so the headline of the strip is in the set's case like every other size's (poster, editorial, kicker and caps
 * set capitals in all of them). Tracking stays the family's because tracked capitals would not keep 40 characters on the page of a strip,
 * and the scale stays 1.0 because the script set's larger headline does not fit the strip's height. (The skyscraper's eyebrow keeps the
 * set's weight and case but no tracking, because tracked capitals of a 15-letter eyebrow do not fit the 106 px column at the 9 px floor;
 * see [withType].)
 */
internal fun SlotType.inStrip() = copy(tracking = null, scale = 1.0)

/**
 * A slot type with this one's weight and face alone, which leaves the family's case, spacing, line height and space before the slot as they
 * are: the type a strip falls back to when the set's case does not fit its words (the strip's last try, LayoutStacks.kt).
 */
internal fun SlotType.weightOnly() = SlotType(weight = weight, font = font)

/**
 * The factors a type set multiplies the family's sizes by in one shape: both the largest and the smallest size of the
 * headline, and of the eyebrow.
 */
internal data class SizeFactor(
    val headline: Double = 1.0,
    val eyebrow: Double = 1.0
)

/** No change of size. */
internal val unchanged = SizeFactor()

/**
 * The size factor of each set in each shape, the one table the fit tests pin (PlanTypeSetFitTest,
 * BannerTypeSetFitTest). A set sets capitals and tracking, which widen words, so where the family's own sizes would not
 * keep the longest copy inside the smallest text area of a shape, the factor takes it down. A shape missing from a
 * set's map is not changed.
 */
internal val typeSetFactors: Map<TypeSet, Map<AspectClass, SizeFactor>> = mapOf(
    TypeSet.POSTER to emptyMap(),
    TypeSet.EDITORIAL to mapOf(
        AspectClass.SKYSCRAPER to SizeFactor(headline = 0.9, eyebrow = 0.9),
        AspectClass.SQUARE to SizeFactor(headline = 0.95, eyebrow = 0.95)
    ),
    TypeSet.KICKER to emptyMap(),
    TypeSet.CAPS to emptyMap(),
    TypeSet.SCRIPT to emptyMap()
)

/**
 * How large this headline's largest size is against the wide banner's 0.2u, at most 1: the gaps of the table were
 * measured on the wide banner, and the accent of a capital grows with the headline. A size with no unit term in u
 * counts as the whole gap.
 */
internal fun headlineShare(maxSize: String, headroom: Double): Double {
    val unitTerms = parseLength(maxSize).terms.filter { it.unit == LengthUnit.U }
    val share = (unitTerms.sumOf { it.value } / headroom / WIDE_HEADLINE_U).coerceIn(0.0, 1.0)

    return share.takeIf { it > 0.0 } ?: 1.0
}

/**
 * The largest headline of the families' wide banner, in u: the size the headline gaps of the table were measured at.
 */
private const val WIDE_HEADLINE_U = 0.2

/**
 * The width of every line a layout of this set draws in place of the family's [classic] width: a hairline, or [classic]
 * itself when the set keeps heavy lines.
 */
internal fun TypeSetStyle.line(classic: String): String = if (hairlines) HAIRLINE_WIDTH else classic

/**
 * The width of a ring, an arc and a rule of [typeSet]: a hairline for the sets that draw them, the orbit ring's width
 * for the others.
 */
internal fun lineWidth(typeSet: TypeSet): String = typeSetStyles[typeSet]?.line(RING_WIDTH) ?: RING_WIDTH

/** The width of the outline of a picture window in [typeSet]. */
internal fun outlineWidth(typeSet: TypeSet): String = typeSetStyles[typeSet]?.line(OUTLINE_WIDTH) ?: OUTLINE_WIDTH
