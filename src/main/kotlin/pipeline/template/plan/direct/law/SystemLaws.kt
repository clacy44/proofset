package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.BadgeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * One system's layout grammar: the [defaults] it supplies for every trait a direction leaves out, and the
 * [placements] it sets for some classes of size whatever the direction's own side words say. These are the only stored
 * system values and the only per-class override that exists.
 */
internal class SystemLaw(
    val id: String,
    val defaults: ArtDirection,
    val placements: Map<AspectClass, Placement>
)

private val photoAtEnd = Placement(Axis.SIDE)
private val photoAtStart = Placement(Axis.SIDE, flipColumns = true)

/** The four systems of the studio, by the id a direction names. */
internal val systemLaws: Map<String, SystemLaw> = listOf(
    SystemLaw(
        id = "red-geometric",
        defaults = ArtDirection(
            arrangement = Arrangement.SPLIT,
            photo = PhotoDirection(tone = PictureTone.DEEP),
            seam = SeamDirection(SeamShape.DIAGONAL, lean = 30),
            riders = listOf(
                RiderDirection(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT, RiderWeight.WIDE, at = 35, length = 60),
                RiderDirection(RiderKind.GHOST, RiderSide.PHOTO, Role.ACCENT, at = 60, length = 50)
            ),
            ground = Role.SURFACE,
            type = TypeDirection(set = TypeSet.POSTER, accent = AccentTarget.FIRST_WORD)
        ),
        placements = mapOf(
            AspectClass.SQUARE to photoAtStart,
            AspectClass.LANDSCAPE to photoAtEnd,
            AspectClass.WIDE to photoAtEnd,
            AspectClass.STRIP to photoAtEnd
        )
    ),
    SystemLaw(
        id = "calm-round",
        defaults = ArtDirection(
            arrangement = Arrangement.SPLIT,
            seam = SeamDirection(SeamShape.ARC),
            riders = listOf(RiderDirection(RiderKind.ECHO, RiderSide.GROUND, Role.SECONDARY)),
            ground = Role.SURFACE,
            type = TypeDirection(set = TypeSet.CAPS, align = AlignWord.CENTER, accent = AccentTarget.MIDDLE_LINE),
            button = ButtonDirection(place = ButtonPlace.SEAM, shape = ButtonShape.CIRCLE)
        ),
        placements = mapOf(
            AspectClass.LANDSCAPE to photoAtStart,
            AspectClass.WIDE to photoAtEnd,
            AspectClass.STRIP to photoAtStart
        )
    ),
    SystemLaw(
        id = "flash-script",
        defaults = ArtDirection(
            arrangement = Arrangement.SPLIT,
            seam = SeamDirection(SeamShape.STRAIGHT),
            riders = listOf(
                RiderDirection(RiderKind.SWATH, null, Role.PRIMARY, RiderWeight.WIDE),
                RiderDirection(RiderKind.DOTS, RiderSide.GROUND, Role.PRIMARY, at = 15)
            ),
            ground = Role.SURFACE,
            type = TypeDirection(set = TypeSet.POSTER, accent = AccentTarget.LAST_WORD, accentFace = AccentFace.SCRIPT),
            badge = BadgeDirection(BadgeStyle.PILL, FillRole.ACCENT)
        ),
        placements = mapOf(
            AspectClass.LANDSCAPE to photoAtEnd,
            AspectClass.WIDE to photoAtEnd,
            AspectClass.SQUARE to photoAtEnd
        )
    ),
    SystemLaw(
        id = "tinted-field",
        defaults = ArtDirection(
            arrangement = Arrangement.FULL,
            photo = PhotoDirection(tone = PictureTone.TINTED),
            ground = Role.PRIMARY,
            type = TypeDirection(set = TypeSet.KICKER),
            button = ButtonDirection(place = ButtonPlace.OWN)
        ),
        placements = emptyMap()
    )
).associateBy { it.id }

/** The photograph's place as a sentence names it. */
private fun Placement.phrase(): String = when {
    axis == Axis.UPRIGHT && flipRows -> "at the bottom"
    axis == Axis.UPRIGHT -> "on top"
    flipColumns -> "at the start"
    else -> "at the end"
}

private fun Placement.sameAs(other: Placement): Boolean =
    axis == other.axis && flipRows == other.flipRows && flipColumns == other.flipColumns

/**
 * [this] with every trait it leaves out filled in from [system]. The direction is read as it was decoded, so a trait
 * that has its default value, which is what leaving it out comes to, is filled in; a trait the direction sets to
 * something else stays as the direction wrote it. The traits are the arrangement, the seam, the riders, the ground, the
 * photograph's tone, the type set, the alignment word, the accent and its face, the button's place and shape, and the badge.
 */
internal fun ArtDirection.filledFrom(system: ArtDirection): ArtDirection {
    val blank = ArtDirection()

    return copy(
        arrangement = if (arrangement == blank.arrangement) system.arrangement else arrangement,
        photo = photo.copy(tone = if (photo.tone == blank.photo.tone) system.photo.tone else photo.tone),
        seam = seam ?: system.seam,
        riders = riders.ifEmpty { system.riders },
        ground = if (ground == blank.ground) system.ground else ground,
        type = type.copy(
            set = if (type.set == blank.type.set) system.type.set else type.set,
            align = if (type.align == blank.type.align) system.type.align else type.align,
            accent = if (type.accent == blank.type.accent) system.type.accent else type.accent,
            accentFace = if (type.accentFace == blank.type.accentFace) system.type.accentFace else type.accentFace
        ),
        button = button.copy(
            place = if (button.place == blank.button.place) system.button.place else button.place,
            shape = if (button.shape == blank.button.shape) system.button.shape else button.shape
        ),
        badge = badge ?: system.badge
    )
}

/**
 * The direction under the system it names. A direction that names none, or one the studio does not know, is its own
 * ([notes] says so for an unknown one). The system fills in what the direction leaves out and sets the photograph's side in
 * the classes it has a word for; where that differs from the direction's own word, [notes] says so.
 */
internal fun resolveSystem(direction: ArtDirection, notes: MutableList<LawNote>): Resolved {
    val id = direction.system ?: return Resolved(direction, emptyMap())
    val law = systemLaws[id]

    if (law == null) {
        notes += LawNote(null, "The system $id is not one the studio knows, so the direction stands as it is.")
        return Resolved(direction, emptyMap())
    }

    val filled = direction.filledFrom(law.defaults)

    for ((shape, placement) in law.placements) {
        val own = placementOf(shape, filled.photo)

        if (!own.sameAs(placement))
            notes += LawNote(shape, "The $id system puts the photograph ${placement.phrase()} in the ${shape.word}, where the direction put it ${own.phrase()}.")
    }

    return Resolved(filled, law.placements)
}
