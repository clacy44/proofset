package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LEAN_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.kindsNeedingSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.sidesOfKind
import kotlinx.serialization.serializer

/** The word an answer writes for this choice: the name the choice has on the wire. */
internal inline fun <reified E : Enum<E>> E.directionWord(): String = serializer<E>().descriptor.getElementName(ordinal)

/** The side [rider] lies on: the one it writes, or its kind's own. */
fun sideOf(rider: RiderDirection): RiderSide = rider.side ?: sidesOfKind.getValue(rider.kind).first()

/**
 * Why [answer] is not a direction the studio may expand: the sentences, each naming the field, in the order the checks
 * found them; empty when it is one. The reader (decodeDirected) has already refused what is not of the model's shape;
 * this checks the lengths, the ranges and which choices go with which. A split with no seam has a straight edge, so a
 * rider that needs a seam is allowed on it. [offered] are the type sets the campaign offers: a type set that is not
 * among them is refused, and so is a script second face unless the script set is among them, because nothing else
 * widens the brand's faces. The characters of the name and the idea are checked when the plan is, and not here.
 */
fun answerProblems(answer: DirectedAnswer, offered: List<TypeSet> = TypeSet.entries): List<String> = buildList {
    if (answer.name.length !in MIN_NAME_LENGTH..MAX_NAME_LENGTH)
        add("name: has ${answer.name.length} characters; use $MIN_NAME_LENGTH to $MAX_NAME_LENGTH")

    if (answer.idea.length > MAX_IDEA_LENGTH)
        add("idea: has ${answer.idea.length} characters; use at most $MAX_IDEA_LENGTH, on one line")

    addAll(artProblems(answer.direction, offered))
}

private fun artProblems(direction: ArtDirection, offered: List<TypeSet>): List<String> = buildList {
    val arrangement = direction.arrangement.directionWord()

    if (direction.seam != null && direction.arrangement != Arrangement.SPLIT)
        add("seam: the arrangement is $arrangement and only a split has a seam; leave the seam out")

    if (direction.seam?.shape == SeamShape.DIAGONAL && direction.seam.lean !in LEAN_CHOICES)
        add("seam.lean: is ${direction.seam.lean}; use one of ${LEAN_CHOICES.joinToString(", ")}")

    if (direction.arrangement == Arrangement.INSET && direction.photo.mask == PictureMask.NONE)
        add("photo.mask: an inset needs a mask; use one of arch, archOutlined, circle, circleOutlined, ellipse or framed")

    if (direction.arrangement != Arrangement.INSET && direction.photo.mask != PictureMask.NONE)
        add("photo.mask: the arrangement is $arrangement and only an inset has a mask; use none")

    if (direction.ground == Role.SECONDARY)
        add("ground: secondary is a line color and no ground for words; use primary, accent, surface or ink")

    if (direction.button.place == ButtonPlace.SEAM && direction.arrangement == Arrangement.FULL)
        add("button.place: a full photograph has no seam for the button to ride; use column or own")

    if (direction.type.set !in offered)
        add("type.set: ${direction.type.set.directionWord()} is not among the type sets offered: ${offered.words()}")

    if (direction.type.accentFace == AccentFace.SCRIPT && TypeSet.SCRIPT !in offered)
        add("type.accentFace: script is a second face that only a campaign that offers the script type set may use")

    if (direction.riders.size > MAX_RIDERS)
        add("riders: has ${direction.riders.size}; use at most $MAX_RIDERS")

    direction.riders.forEachIndexed { index, rider -> addAll(riderProblems(direction, rider, "riders[$index]")) }
}

private fun riderProblems(direction: ArtDirection, rider: RiderDirection, where: String): List<String> = buildList {
    val kind = rider.kind.directionWord()
    val sides = sidesOfKind.getValue(rider.kind)

    if (sideOf(rider) !in sides)
        add("$where.side: a $kind may lie on ${sides.words()}, not ${sideOf(rider).directionWord()}")

    if (rider.kind in kindsNeedingSeam && direction.arrangement != Arrangement.SPLIT)
        add("$where.kind: a $kind needs a seam and only a split has one; use a swath or dots, or a split")

    if (rider.at !in 0..100)
        add("$where.at: is ${rider.at}; use 0 to 100")

    if (rider.length !in MIN_RIDER_LENGTH..100)
        add("$where.length: is ${rider.length}; use $MIN_RIDER_LENGTH to 100")

    if (rider.opacity != null && rider.opacity !in MIN_OPACITY..MAX_OPACITY)
        add("$where.opacity: is ${rider.opacity}; use $MIN_OPACITY to $MAX_OPACITY, or null for the kind's own")
}

/** The words of these choices as an answer writes them, with commas between. */
internal inline fun <reified E : Enum<E>> Iterable<E>.words(): String = joinToString(", ") { it.directionWord() }
