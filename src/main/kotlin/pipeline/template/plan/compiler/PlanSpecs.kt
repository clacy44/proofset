package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.Role

internal fun heroSpec(picture: Picture, background: Role, outline: String): HeroSpec {
    val mask = when (picture.mask) {
        PictureMask.NONE, PictureMask.FRAMED -> null
        PictureMask.ELLIPSE -> Mask(ShapeKind.ELLIPSE)
        PictureMask.ARCH, PictureMask.ARCH_OUTLINED -> Mask(ShapeKind.ARCH)
        PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED -> Mask(ShapeKind.ELLIPSE)
    }

    val round = picture.mask == PictureMask.CIRCLE || picture.mask == PictureMask.CIRCLE_OUTLINED
    val outlined = picture.mask == PictureMask.ARCH_OUTLINED || picture.mask == PictureMask.CIRCLE_OUTLINED
    val (focusX, focusY) = focusPointOf(picture.focus)

    val frameRole = if (background == Role.SURFACE) Role.INK else Role.SURFACE

    val stroke = when {
        outlined -> StrokeSpec(outlineColor(background), outline)
        picture.mask == PictureMask.FRAMED -> StrokeSpec(brand(frameRole), FRAME_WIDTH)
        else -> null
    }

    return HeroSpec(
        box = box(picture.area, if (round) 1.0 else null),
        mask = mask,
        focusX = focusX,
        focusY = focusY,
        zoom = picture.zoom / 100.0,
        stroke = stroke,
        tone = toneOf(picture.tone, background)
    )
}

/**
 * The logo box: the base family's width and its height times 0.8, 1 or 1.25, set against the chosen corner of the
 * artboard and anchored there. The engine shrinks the box to the logo's own shape and moves it into the safe area.
 */
internal fun logoBox(base: ClassLayout, logo: PlanLogo): BoxSpec {
    val factor = when (logo.size) {
        LogoSize.SMALL -> 0.8
        LogoSize.REGULAR -> 1.0
        LogoSize.LARGE -> 1.25
    }

    return placedLogoBox(logo.place, base.logo.w, scaled(base.logo.h, factor))
}

/**
 * The logo box of [width] and [height] (length expressions) set against the corner [place] of the artboard and anchored there: where the box starts so that it ends at an edge, or is
 * centered, is the artboard's far edge (or its middle) less the box's own length. The one place that says it: the logo of a layout ([logoBox]) and the story's own scale of it (PlanStory.kt).
 */
internal fun placedLogoBox(place: LogoCorner, width: String, height: String): BoxSpec {
    val widthTerms = parseLength(width).terms
    val heightTerms = parseLength(height).terms

    fun far(edge: LengthTerm, length: List<LengthTerm>, share: Double) = lengthOf(
        listOf(edge) + length.map { LengthTerm(-it.value * share, it.unit) }
    )

    val x = when (place) {
        LogoCorner.TOP_LEFT, LogoCorner.BOTTOM_LEFT -> "0w"
        LogoCorner.TOP, LogoCorner.BOTTOM -> far(LengthTerm(0.5, LengthUnit.W), widthTerms, 0.5)
        LogoCorner.TOP_RIGHT, LogoCorner.BOTTOM_RIGHT -> far(LengthTerm(1.0, LengthUnit.W), widthTerms, 1.0)
    }

    val y = when (place) {
        LogoCorner.TOP_LEFT, LogoCorner.TOP, LogoCorner.TOP_RIGHT -> "0h"
        LogoCorner.BOTTOM_LEFT, LogoCorner.BOTTOM, LogoCorner.BOTTOM_RIGHT -> far(LengthTerm(1.0, LengthUnit.H), heightTerms, 1.0)
    }

    val anchor = when (place) {
        LogoCorner.TOP_LEFT -> Anchor.TOP_LEFT
        LogoCorner.TOP -> Anchor.TOP
        LogoCorner.TOP_RIGHT -> Anchor.TOP_RIGHT
        LogoCorner.BOTTOM_LEFT -> Anchor.BOTTOM_LEFT
        LogoCorner.BOTTOM -> Anchor.BOTTOM
        LogoCorner.BOTTOM_RIGHT -> Anchor.BOTTOM_RIGHT
    }

    return BoxSpec(
        x = x,
        y = y,
        w = width,
        h = lengthOf(heightTerms),
        anchor = anchor
    )
}

internal fun badgeSpec(badge: Badge, base: ClassLayout): BadgeSpec {
    val shape = when (badge.shape) {
        BadgeStyle.CIRCLE -> BadgeShape.CIRCLE
        BadgeStyle.BURST -> BadgeShape.BURST
        BadgeStyle.PILL -> BadgeShape.PILL
        BadgeStyle.RIBBON -> BadgeShape.RIBBON
    }

    val round = badge.shape == BadgeStyle.CIRCLE || badge.shape == BadgeStyle.BURST
    val fill = if (badge.color == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT

    return BadgeSpec(
        box = box(badge.area, if (round) 1.0 else null),
        shape = shape,
        fill = brand(fill),
        textColor = textColorOn(fill),
        font = "brand:text",
        weight = 800,
        maxSize = base.badge?.maxSize ?: "0.045u",
        rotation = badge.tilt.toDouble(),
        // A pill is as large as its words need, not as large as the area the plan gives it (a one-word badge in a wide
        // area would be a lozenge).
        hug = badge.shape == BadgeStyle.PILL
    )
}

/** The point of a picture that a focus word keeps in view when the picture is zoomed: its x and y as shares of the picture (the one place that says it). */
internal fun focusPointOf(focus: PictureFocus): Pair<Double, Double> = when (focus) {
    PictureFocus.CENTER -> 0.5 to 0.5
    PictureFocus.TOP -> 0.5 to 0.3
    PictureFocus.BOTTOM -> 0.5 to 0.7
    PictureFocus.LEFT -> 0.3 to 0.5
    PictureFocus.RIGHT -> 0.7 to 0.5
}
