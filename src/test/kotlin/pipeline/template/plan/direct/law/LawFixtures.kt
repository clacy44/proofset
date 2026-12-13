package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/** The campaign every expansion in the tests is made for. */
internal val lawCampaign = DirectionCampaign("Law Test", "A plan made by the laws from a direction.", PlanType.DIAGONAL)

/** The direction expanded for [lawCampaign]. */
internal fun expanded(direction: ArtDirection, campaign: DirectionCampaign = lawCampaign): Expansion = expandDirection(direction, campaign)

/** A direction of each style, with the density it is checked at: one that holds to its style's rules and its density's. */
internal class StyleDirection(
    val style: Style,
    val density: Density,
    val direction: ArtDirection
)

private fun rider(kind: RiderKind, color: Role = Role.ACCENT, side: RiderSide? = null) = RiderDirection(kind, side, color)

/** One direction for each of the six styles. */
internal val styleDirections: List<StyleDirection> = listOf(
    StyleDirection(
        Style.MINIMAL,
        Density.BALANCED,
        ArtDirection(
            riders = listOf(rider(RiderKind.OUTLINE, Role.SECONDARY)),
            type = TypeDirection(accent = AccentTarget.LAST_LINE),
            style = Style.MINIMAL,
            density = Density.BALANCED
        )
    ),
    StyleDirection(
        Style.EDITORIAL,
        Density.BALANCED,
        ArtDirection(
            riders = listOf(RiderDirection(RiderKind.BAND, null, Role.INK, RiderWeight.THIN), rider(RiderKind.OUTLINE, Role.INK)),
            type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.END),
            style = Style.EDITORIAL,
            density = Density.BALANCED
        )
    ),
    StyleDirection(
        Style.GEOMETRIC,
        Density.RICH,
        ArtDirection(
            seam = SeamDirection(SeamShape.DIAGONAL, lean = 24),
            riders = listOf(rider(RiderKind.BAND), rider(RiderKind.GHOST), rider(RiderKind.SWATH, Role.PRIMARY)),
            photo = PhotoDirection(tone = PictureTone.DEEP),
            type = TypeDirection(set = TypeSet.POSTER, accent = AccentTarget.FIRST_WORD),
            style = Style.GEOMETRIC,
            density = Density.RICH
        )
    ),
    StyleDirection(
        Style.ORGANIC,
        Density.BALANCED,
        ArtDirection(
            seam = SeamDirection(SeamShape.ARC),
            riders = listOf(rider(RiderKind.ECHO, Role.SECONDARY)),
            type = TypeDirection(align = AlignWord.CENTER, accent = AccentTarget.MIDDLE_LINE),
            style = Style.ORGANIC,
            density = Density.BALANCED
        )
    ),
    StyleDirection(
        Style.BOLD,
        Density.RICH,
        ArtDirection(
            seam = SeamDirection(SeamShape.DIAGONAL, lean = 18),
            riders = listOf(rider(RiderKind.SWATH, Role.PRIMARY), rider(RiderKind.DOTS, Role.PRIMARY, RiderSide.GROUND)),
            type = TypeDirection(set = TypeSet.POSTER, accent = AccentTarget.LAST_WORD, accentFace = AccentFace.SCRIPT),
            style = Style.BOLD,
            density = Density.RICH
        )
    ),
    StyleDirection(
        Style.PHOTO_LED,
        Density.QUIET,
        ArtDirection(
            arrangement = Arrangement.FULL,
            riders = listOf(rider(RiderKind.SWATH, Role.SURFACE)),
            photo = PhotoDirection(tone = PictureTone.TINTED),
            ground = Role.PRIMARY,
            type = TypeDirection(set = TypeSet.KICKER),
            logo = LogoDirection(LogoSize.LARGE),
            style = Style.PHOTO_LED,
            density = Density.QUIET
        )
    )
)
