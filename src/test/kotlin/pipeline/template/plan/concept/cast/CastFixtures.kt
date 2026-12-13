package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/** The roles that are light in the brand of the tests: the surface alone, as the studio reads a brand whose other colors are dark. */
internal val lightSurface = setOf(Role.SURFACE)

/** The rules of a request of [count] candidates with nothing chosen by the person, in round 0, over a brand with a light surface. */
internal fun castRules(count: Int = 3, earlier: List<EarlierDesign> = emptyList(), campaignId: String = ""): CastRules =
    CastRules(count = count, style = null, density = null, round = 0, lightRoles = lightSurface, earlier = earlier, campaignId = campaignId, defaulted = false)

/** A cast cell with the words of the tests: every key given, the reason a sentence. */
internal fun castCell(
    style: Style,
    skeleton: Skeleton,
    riders: List<RiderFamily>,
    ground: GroundClass,
    end: LineEnd = LineEnd.START,
    upright: UprightSide = UprightSide.TOP,
    contrast: TypeContrast,
    reason: String = "It answers the campaign."
) = CastCell(style, skeleton, riders, ground, end, upright, contrast, reason)

/** A bold split with paint on a dark ground, the photograph at the start, and a second face. */
internal val boldPaint = castCell(
    Style.BOLD,
    Skeleton.SPLIT_STRAIGHT,
    listOf(RiderFamily.PAINT),
    GroundClass.DARK,
    contrast = TypeContrast.FACE,
    reason = "Maximum noise: paint across a red field."
)

/** A geometric diagonal split with bands on a light ground, the photograph at the end, and a word in the accent. */
internal val geometricBands = castCell(
    Style.GEOMETRIC,
    Skeleton.SPLIT_DIAGONAL,
    listOf(RiderFamily.BANDS),
    GroundClass.LIGHT,
    end = LineEnd.END,
    contrast = TypeContrast.WORD,
    reason = "Flame energy on a steep cut."
)

/** A photo-led full photograph with a tint, no riders, the photograph at the bottom, and a line in the accent. */
internal val photoTinted = castCell(
    Style.PHOTO_LED,
    Skeleton.FULL_TINTED,
    emptyList(),
    GroundClass.TINTED,
    upright = UprightSide.BOTTOM,
    contrast = TypeContrast.LINE,
    reason = "The chillies fill the frame under a red tint."
)

/** The cast of the three cells above, which a request of three candidates keeps whole. */
internal val validCast = CastAnswer(listOf(boldPaint, geometricBands, photoTinted))
