package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.answerProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densityProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleProblems
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape

/** The name and idea of the answers that carry a probe: a probe holds nothing a model chose, and only asks the rules. */
private const val PROBE_TEXT = "Probe"

/**
 * The directions that stand for the values of a cell when a grid is built are plain: one value set, the rest default.
 * Every list of at most [MAX_RIDERS] rider kinds, in the order of the kinds, each as a list of riders with the same color. */
internal val riderProbes: List<List<RiderDirection>> = (0..MAX_RIDERS).flatMap { size -> kindLists(RiderKind.entries, size) }
    .map { kinds -> kinds.map { RiderDirection(it, color = Role.PRIMARY, weight = RiderWeight.THIN) } }

private fun kindLists(kinds: List<RiderKind>, size: Int): List<List<RiderKind>> =
    if (size == 0)
        listOf(emptyList())
    else
        kinds.indices.flatMap { first -> kindLists(kinds.drop(first), size - 1).map { listOf(kinds[first]) + it } }

/** A split with a straight edge and [riders]: the arrangement the riders of a grid are asked about. */
internal fun splitProbe(riders: List<RiderDirection>): ArtDirection = ArtDirection(riders = riders)

/** The direction of the skeleton [skeleton] and nothing else: a full photograph is tinted or not, as its skeleton says. */
internal fun skeletonProbe(skeleton: Skeleton): ArtDirection = when (skeleton) {
    Skeleton.SPLIT_STRAIGHT -> ArtDirection()
    Skeleton.SPLIT_DIAGONAL -> ArtDirection(seam = SeamDirection(SeamShape.DIAGONAL))
    Skeleton.SPLIT_ARC -> ArtDirection(seam = SeamDirection(SeamShape.ARC))
    Skeleton.FULL_TINTED -> ArtDirection(arrangement = Arrangement.FULL, photo = PhotoDirection(tone = PictureTone.TINTED))
    Skeleton.FULL_SCRIM -> ArtDirection(arrangement = Arrangement.FULL)
    Skeleton.INSET_ROUND -> ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.ARCH))
    Skeleton.INSET_FRAMED -> ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.FRAMED))
}

/** The skeletons that are splits, the only ones whose riders a cell assigns: the laws leave every rider out of the others. */
internal val splitSkeletons: Set<Skeleton> = setOf(Skeleton.SPLIT_STRAIGHT, Skeleton.SPLIT_DIAGONAL, Skeleton.SPLIT_ARC)

/** The roles a ground of class [ground] may be, given the roles of the brand that are light; secondary is no ground. */
internal fun groundRoles(ground: GroundClass, lightRoles: Set<Role>): List<Role> {
    val roles = Role.entries.filter { it != Role.SECONDARY }

    return when (ground) {
        GroundClass.LIGHT -> roles.filter { it in lightRoles }
        GroundClass.DARK -> roles.filter { it !in lightRoles }
        GroundClass.TINTED -> roles
    }
}

/** The direction whose ground is [role] and whose photograph is tinted exactly when [ground] is the tinted class. */
internal fun groundProbe(ground: GroundClass, role: Role): ArtDirection =
    ArtDirection(ground = role, photo = PhotoDirection(tone = if (ground == GroundClass.TINTED) PictureTone.TINTED else PictureTone.NONE))

/** Every pair of an accent target and an accent face, each as the direction that sets the type that way. */
internal val typeProbes: List<ArtDirection> = AccentTarget.entries.flatMap { accent ->
    AccentFace.entries.map { face -> ArtDirection(type = TypeDirection(accent = accent, accentFace = face)) }
}

/** The four places of the photograph: its end in a landscape or wide banner by its side in an upright size. */
internal val photoPositions: List<PhotoPosition> = LineEnd.entries.flatMap { end -> UprightSide.entries.map { PhotoPosition(end, it) } }

/**
 * True when [direction] is one the studio may expand (the reader's own checks pass) and neither [style] nor [density]
 * (null: any) has a sentence about it on one of [axes]. A sentence of the rules begins with the name of its axis and a
 * colon, so an axis is matched by that beginning. [lightRoles] are the roles whose color in the brand kit is light.
 */
internal fun directionFits(
    direction: ArtDirection,
    style: Style,
    density: Density?,
    lightRoles: Set<Role>,
    axes: Set<String>
): Boolean {
    if (answerProblems(DirectedAnswer(PROBE_TEXT, PROBE_TEXT, direction)).isNotEmpty())
        return false

    val problems = styleProblems(direction, style, lightRoles) + density?.let { densityProblems(direction, it) }.orEmpty()

    return problems.none { sentence -> axes.any { sentence.startsWith("$it:") } }
}
