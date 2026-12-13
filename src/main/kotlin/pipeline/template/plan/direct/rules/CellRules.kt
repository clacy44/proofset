package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The skeleton of a design, the first of the five visible axes of a cell: the arrangement with the shape of its edge or
 * the mask of its window. [phrase] is how a sentence names it.
 */
@Serializable
enum class Skeleton(val phrase: String) {
    @SerialName("splitStraight") SPLIT_STRAIGHT("a split with a straight edge"),
    @SerialName("splitDiagonal") SPLIT_DIAGONAL("a split with a diagonal edge"),
    @SerialName("splitArc") SPLIT_ARC("a split with an arc edge"),
    @SerialName("fullTinted") FULL_TINTED("a full photograph with a tint"),
    @SerialName("fullScrim") FULL_SCRIM("a full photograph with a scrim"),
    @SerialName("insetRound") INSET_ROUND("an inset in an arch, circle or ellipse"),
    @SerialName("insetFramed") INSET_FRAMED("an inset in a frame")
}

/** The family of a rider, as the second axis of a cell names it: bands, rounds or paint. [phrase] is how a sentence names it. */
@Serializable
enum class RiderFamily(val phrase: String) {
    @SerialName("bands") BANDS("bands"),
    @SerialName("rounds") ROUNDS("rounds"),
    @SerialName("paint") PAINT("paint")
}

/** The class of the ground, the third axis of a cell: light, dark, or tinted by the photograph's tone. */
@Serializable
enum class GroundClass(val phrase: String) {
    @SerialName("light") LIGHT("a light ground"),
    @SerialName("dark") DARK("a dark ground"),
    @SerialName("tinted") TINTED("a tinted ground")
}

/** The class of the type contrast, the fifth axis of a cell: none, a line, a word, or a second face. */
@Serializable
enum class TypeContrast(val phrase: String) {
    @SerialName("none") NONE("no type contrast"),
    @SerialName("line") LINE("a line in the accent"),
    @SerialName("word") WORD("a word in the accent"),
    @SerialName("face") FACE("a second face")
}

/** The photograph's position, the fourth axis of a cell: its end in a landscape or a wide banner, and its side in an upright size. */
data class PhotoPosition(
    val end: LineEnd,
    val upright: UprightSide
)

/**
 * The cell a candidate is assigned: a value on each of the five visible axes of a design, and, for the one candidate of a cut-out campaign
 * whose backdrop is toned, the [tone] (it is no axis of variety). An axis that is null is not assigned and is not checked.
 */
data class DirectionCell(
    val skeleton: Skeleton? = null,
    val riders: Set<RiderFamily>? = null,
    val ground: GroundClass? = null,
    val position: PhotoPosition? = null,
    val contrast: TypeContrast? = null,
    val tone: PictureTone? = null
)

/** The skeletons the echo reads on: its rings follow an arc seam or a round window; across a straight or a diagonal edge they read as stray lines. */
private val echoSkeletons = setOf(Skeleton.SPLIT_ARC, Skeleton.INSET_ROUND)

/**
 * True when a rider of [kind] reads on [skeleton] (null: not assigned): the echo only with an arc seam or a round inset mask, every
 * other kind on every skeleton (dots read beside a diagonal stroke and a frame). The laws and the rules both ask this.
 */
fun riderReadsOn(kind: RiderKind, skeleton: Skeleton?): Boolean = kind != RiderKind.ECHO || skeleton == null || skeleton in echoSkeletons

/**
 * True when [direction] is a split with an echo that does not read on its seam: the sentence of the cell check then tells the model to
 * write dots or another rider. An inset and a full photograph have no riders drawn, so they are not asked.
 */
fun hasUnreadEcho(direction: ArtDirection): Boolean =
    direction.arrangement == Arrangement.SPLIT && direction.riders.any { !riderReadsOn(it.kind, skeletonOf(direction)) }

/** The skeleton of a split whose seam has [shape] (null: a straight one). */
fun splitSkeletonOf(shape: SeamShape?): Skeleton = when (shape ?: SeamShape.STRAIGHT) {
    SeamShape.STRAIGHT -> Skeleton.SPLIT_STRAIGHT
    SeamShape.DIAGONAL -> Skeleton.SPLIT_DIAGONAL
    SeamShape.ARC -> Skeleton.SPLIT_ARC
}

/** The skeleton of [direction]: an inset with no mask reads as the framed one. */
fun skeletonOf(direction: ArtDirection): Skeleton = when (direction.arrangement) {
    Arrangement.SPLIT -> splitSkeletonOf(direction.seam?.shape)
    Arrangement.FULL -> if (direction.photo.tone == PictureTone.TINTED) Skeleton.FULL_TINTED else Skeleton.FULL_SCRIM
    Arrangement.INSET -> when (direction.photo.mask) {
        PictureMask.NONE, PictureMask.FRAMED -> Skeleton.INSET_FRAMED
        PictureMask.ELLIPSE, PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE,
        PictureMask.CIRCLE_OUTLINED -> Skeleton.INSET_ROUND
    }
}

/** The families of the riders of [direction]: band, ghost and outline are bands; echo and dots are rounds; swath is paint. */
fun riderFamiliesOf(direction: ArtDirection): Set<RiderFamily> = direction.riders.mapTo(mutableSetOf()) {
    when (it.kind) {
        RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE -> RiderFamily.BANDS
        RiderKind.ECHO, RiderKind.DOTS -> RiderFamily.ROUNDS
        RiderKind.SWATH -> RiderFamily.PAINT
    }
}

/**
 * The class of the ground of [direction]: tinted when the photograph is toned in the ground's color, else light when the
 * brand's color for its role is light ([lightRoles]), else dark.
 */
fun groundClassOf(direction: ArtDirection, lightRoles: Set<Role> = LIGHT_ROLES): GroundClass = when {
    direction.photo.tone == PictureTone.TINTED -> GroundClass.TINTED
    direction.ground in lightRoles -> GroundClass.LIGHT
    else -> GroundClass.DARK
}

/** The position of the photograph of [direction]: its end in a landscape or wide banner and its side in an upright size. */
fun positionOf(direction: ArtDirection): PhotoPosition = PhotoPosition(direction.photo.end, direction.photo.upright)

/** The class of the type contrast of [direction]: a second face before a word in the accent before a line before none. */
fun contrastOf(direction: ArtDirection): TypeContrast = when {
    direction.type.accentFace != AccentFace.SAME -> TypeContrast.FACE
    direction.type.accent == AccentTarget.FIRST_WORD || direction.type.accent == AccentTarget.LAST_WORD -> TypeContrast.WORD
    direction.type.accent == AccentTarget.NONE -> TypeContrast.NONE
    else -> TypeContrast.LINE
}

/** The value of [direction] on each of the five visible axes, with [lightRoles] as the roles whose color is light. */
fun writtenCellOf(direction: ArtDirection, lightRoles: Set<Role> = LIGHT_ROLES): DirectionCell = DirectionCell(
    skeleton = skeletonOf(direction),
    riders = riderFamiliesOf(direction),
    ground = groundClassOf(direction, lightRoles),
    position = positionOf(direction),
    contrast = contrastOf(direction)
)

/**
 * Why [direction] does not honor [cell]: one sentence for each assigned axis that it misses, naming the axis, what the
 * cell asks for and what the direction has; empty when it honors every assigned axis. [lightRoles] are the roles whose
 * color in the brand kit is light.
 */
fun cellProblems(direction: ArtDirection, cell: DirectionCell, lightRoles: Set<Role> = LIGHT_ROLES): List<String> = buildList {
    val skeleton = skeletonOf(direction)
    val families = riderFamiliesOf(direction)
    val ground = groundClassOf(direction, lightRoles)
    val position = positionOf(direction)
    val contrast = contrastOf(direction)

    if (cell.skeleton != null && cell.skeleton != skeleton)
        add("skeleton: this candidate's cell asks for ${cell.skeleton.phrase}; the direction is ${skeleton.phrase}")

    if (cell.riders != null && cell.riders != families)
        add("riders: this candidate's cell asks for ${cell.riders.named()}; the direction has ${families.named()}")

    if (cell.riders != null && hasUnreadEcho(direction))
        add("riders: an echo reads only on an arc seam or a round inset: write dots or another rider")

    if (cell.ground != null && cell.ground != ground)
        add("ground: this candidate's cell asks for ${cell.ground.phrase}; the direction has ${ground.phrase}")

    if (cell.position != null && cell.position != position)
        add("photograph: this candidate's cell asks for ${cell.position.phrase()}; the direction has ${position.phrase()}")

    if (cell.contrast != null && cell.contrast != contrast)
        add("type contrast: this candidate's cell asks for ${cell.contrast.phrase}; the direction has ${contrast.phrase}")

    if (cell.tone != null && cell.tone != direction.photo.tone)
        add("tone: this candidate's cell asks for photo.tone \"${cell.tone.name.lowercase()}\"; the direction has \"${direction.photo.tone.name.lowercase()}\"")
}

internal fun Set<RiderFamily>.named(): String = if (isEmpty()) "no riders" else joinToString(" and ") { it.phrase }

internal fun PhotoPosition.phrase(): String = "photo.end \"${end.directionWord()}\" and photo.upright \"${upright.directionWord()}\""
