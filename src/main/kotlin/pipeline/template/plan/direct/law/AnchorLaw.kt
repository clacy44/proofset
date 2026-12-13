package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.min

/** The least shorter side, in pixels, that the smallest size of a class must have for a disc to ride its seam. */
private const val DISC_MIN_UNIT = 480

/** Whether the smallest built-in size of [shape] has a shorter side of at least [DISC_MIN_UNIT] pixels, so a disc may ride its seam. */
internal fun discRoom(shape: AspectClass): Boolean =
    builtInFormats().filter { aspectClassOf(it) == shape }.minOf { min(it.width, it.height) } >= DISC_MIN_UNIT

/**
 * What the button takes in [shape]. The wide banner keeps it in the text's stack, under the words, and the strip gives it
 * an area of its own, never a disc; [notes] says so when the direction asked for another place. In
 * the other classes the direction's place decides: the column, an area of its own, or a disc on the seam. A disc is asked
 * only where [discRoom] says so, [discCells] has an area for it and the arrangement has an edge to ride; elsewhere the
 * button stays in the column and [notes] says so.
 */
internal fun treatmentOf(shape: AspectClass, axis: Axis, direction: ArtDirection, notes: MutableList<LawNote>): Treatment {
    val place = direction.button.place

    if (shape == AspectClass.WIDE) {
        if (place != ButtonPlace.COLUMN)
            notes += LawNote(shape, "The wide sets the button under the words: a column of its own is the strip's, and a disc on the seam is for larger sizes.")

        return Treatment.COLUMN
    }

    if (shape == AspectClass.STRIP) {
        if (place == ButtonPlace.SEAM)
            notes += LawNote(shape, "The strip keeps the button in an area of its own: a disc on the seam is for larger sizes.")

        return Treatment.OWN
    }

    return when {
        place == ButtonPlace.COLUMN -> Treatment.COLUMN
        place == ButtonPlace.OWN -> Treatment.OWN
        direction.arrangement == Arrangement.FULL -> {
            notes += LawNote(shape, "The ${shape.word} keeps the button in the column: a full photograph has no seam for it to ride.")
            Treatment.COLUMN
        }
        !discRoom(shape) -> {
            notes += LawNote(shape, "The ${shape.word} keeps the button in the column: no size of it is 480 pixels or more on its shorter side.")
            Treatment.COLUMN
        }
        discCells(shape, axis) == null -> {
            notes += LawNote(shape, "The ${shape.word} keeps the button in the column: no area of whole cells holds a disc there within a fifth of the shorter side.")
            Treatment.COLUMN
        }
        else -> Treatment.DISC
    }
}

private fun FillRole.other(): FillRole = if (this == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY

/**
 * The button of [shape] in [area] (null when it ends the text column). A disc is a circle that straddles the picture. A
 * circle needs an area of its own, so a circle that stays in the column is a pill. A button whose color is the color of
 * the ground it sits on takes the other color. [notes] says what was changed.
 */
internal fun buttonOf(
    shape: AspectClass,
    direction: ArtDirection,
    treatment: Treatment,
    area: Area?,
    notes: MutableList<LawNote>
): Button {
    val written = direction.button
    var look = written.shape
    var color = written.color

    if (treatment == Treatment.DISC)
        look = ButtonShape.CIRCLE

    if (look == ButtonShape.CIRCLE && area == null) {
        look = ButtonShape.PILL
        notes += LawNote(shape, "The ${shape.word} sets the button as a pill: a circle needs an area of its own.")
    }

    if (look == ButtonShape.CIRCLE && shape == AspectClass.STRIP) {
        look = ButtonShape.PILL
        notes += LawNote(shape, "The strip sets the button as a pill: it is too low for a round one.")
    }

    if (direction.ground.name == color.name) {
        color = color.other()
        notes += LawNote(shape, "The ${shape.word} gives the button the other color: it is the color of the ground it sits on.")
    }

    return Button(
        area = area,
        color = color,
        shape = look,
        icon = written.icon,
        straddle = treatment == Treatment.DISC
    )
}

/** The logo of [shape], at the top left of the canonical layout; narrow classes give it the small size. */
internal fun logoOf(shape: AspectClass, direction: ArtDirection): PlanLogo {
    val narrow = shape == AspectClass.SKYSCRAPER || shape == AspectClass.WIDE || shape == AspectClass.STRIP

    return PlanLogo(LogoCorner.TOP_LEFT, if (narrow) LogoSize.SMALL else direction.logo.size)
}

/** The badge of [shape] in [area], or null when the direction has none or the class has no room for one (and [notes] says so). */
internal fun badgeOf(shape: AspectClass, direction: ArtDirection, area: Area?, notes: MutableList<LawNote>): Badge? {
    val written = direction.badge ?: return null

    if (area == null) {
        notes += LawNote(shape, "The ${shape.word} leaves out the badge: it has no room for one.")
        return null
    }

    return Badge(area, written.shape, written.color, 0)
}
