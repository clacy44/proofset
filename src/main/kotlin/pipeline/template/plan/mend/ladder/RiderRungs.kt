package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroAssetOf
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The places along the seam, in percent, a rider is slid to; the rider's own place is left out. */
private val slidePlaces = listOf(10, 20, 35, 50, 65, 80, 90)

/** What a rider's length is multiplied by, in turn, when it is shortened. */
private val shrinkFactors = listOf(0.7, 0.45)

/** The opacities, in percent, a band, ghost, outline or swath is faded to, in turn. */
private val fadeSteps = listOf(60, 40)

/** The opacity, in percent, an echo or dots are faded to: the floor ([MIN_OPACITY]); nothing is written under it. */
private val paleSteps = listOf(MIN_OPACITY)

/** The opacity, in percent, a band that covers the product is faded to: under 80 percent it does not hide (PictureOutlines.kt). */
private const val BAND_FADE_FOR_COVER = 60

private const val WHOLE = 100

private const val HALF = 50

private const val QUARTER = 25

/** How many places an outline is slid to, the nearest first. */
private const val OUTLINE_SLIDES = 3

private const val THREE_QUARTERS = 75

/** The riders that lie on the seam and can be slid along it: a band, a ghost and an outline. */
private val onTheSeam = setOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE)

/** The riders that lie behind the words and are mended by fading and cutting back: an echo and dots. */
private val behindTheWords = setOf(RiderKind.ECHO, RiderKind.DOTS)

/**
 * The steps, in the order the ladder takes them, that mend rider number [index] of [layout] (counted from 0) of the
 * shape [shape] for [fault]. [failing] says where along the seam, from 0 to 1, the words or the product lie that the
 * rider spoils, covers or crosses; a step that has a choice of direction takes the one away from it first. No step
 * leaves the opacity below [MIN_OPACITY] or the length below [MIN_RIDER_LENGTH].
 *
 * A band or a ghost has the steps of [bandRungs], an outline those of [outlineRungs]; no list holds more than [MAX_RIDER_RUNGS] steps. An echo and
 * dots are faded to the floor where they are above it, cut back to the half of the seam away from the words, and taken out; they
 * never cross the product in a law layout, so for a cover or a crossing they are taken out at once. A swath is faded and
 * taken out; it has its own place at the two ends of the edge, so sliding or shortening it changes nothing. Whatever
 * leaves a thin strip showing is taken out.
 */
internal fun riderRungs(shape: AspectClass, layout: ShapeLayout, index: Int, fault: LadderFault, failing: Double?): List<Rung> {
    val rider = layout.riders[index]
    val change = RiderChange(shape, layout, index, fault)
    val removal = change.removal()

    return when {
        fault == LadderFault.LEFTOVER -> listOf(removal)
        rider.kind in behindTheWords -> behindRungs(change, failing) + removal
        rider.kind == RiderKind.OUTLINE -> outlineRungs(change, failing) + removal
        rider.kind in onTheSeam -> bandRungs(change, failing) + removal
        else -> if (fault == LadderFault.WORDS) change.fades(fadeSteps) + removal else listOf(removal)
    }
}

/** The part of a shape's layout that one rider's steps change, with the words they are written in. */
private class RiderChange(
    val shape: AspectClass,
    val layout: ShapeLayout,
    val index: Int,
    val fault: LadderFault
) {

    val rider: Rider = layout.riders[index]

    private val name = "${shape.word}: rider ${index + 1}, the ${rider.kind.name.lowercase()},"

    private fun with(changed: Rider): ShapeLayout {
        val riders = layout.riders.mapIndexed { i, own -> if (i == index) changed else own }

        return layout.copy(riders = riders)
    }

    fun slide(to: Int) = Rung(
        MendKind.RIDER_SLID,
        with(rider.copy(at = to)),
        "$name was slid along the seam from ${rider.at} to $to percent, so that it ${fault.effect()}."
    )

    fun thin(to: RiderWeight) = Rung(
        MendKind.RIDER_THINNED,
        with(rider.copy(weight = to)),
        "$name was drawn thinner, from ${rider.weight.name.lowercase()} to ${to.name.lowercase()}, so that it ${fault.effect()}."
    )

    /** [thinner], this rider at a thinner weight, slid to the place nearest its own that lies away from [failing]; null where there is none. */
    fun slideAway(thinner: Rider, failing: Double?): Rung? {
        val away = failing?.let { it * WHOLE }
        val place = slidePlaces
            .filter { it != rider.at && spanOf(it, rider.length) != spanOf(rider.at, rider.length) }
            .minWithOrNull(compareBy({ abs(it - rider.at) }, { -abs(it - (away ?: rider.at.toDouble())) }))
            ?: return null
        val weight = if (thinner.weight == rider.weight) "" else "drawn ${thinner.weight.name.lowercase()} and "

        return Rung(
            MendKind.RIDER_SLID,
            with(thinner.copy(at = place)),
            "$name was ${weight}slid along the seam from ${rider.at} to $place percent, so that it ${fault.effect()}."
        )
    }

    /** [thinner], this rider at a thinner weight, shortened to [to] percent of the seam from the end of its span that lies away from [failing]. */
    fun shortenAway(thinner: Rider, to: Int, failing: Double?): Rung {
        val whole = spanOf(rider.at, rider.length)
        val keepStart = (failing ?: 0.0) >= HALF / WHOLE.toDouble()
        val at = if (keepStart) whole.first + to / 2 else whole.last - to / 2
        val weight = if (thinner.weight == rider.weight) "" else "drawn ${thinner.weight.name.lowercase()} and "

        return Rung(
            MendKind.RIDER_SHRUNK,
            with(thinner.copy(length = to, at = at.coerceIn(0, WHOLE))),
            "$name was ${weight}shortened from ${rider.length} to $to percent of the seam, from the end away from the fault, so that it ${fault.effect()}."
        )
    }

    fun shorten(to: Int, at: Int = rider.at) = Rung(
        MendKind.RIDER_SHRUNK,
        with(rider.copy(length = to, at = at)),
        "$name was shortened from ${rider.length} to $to percent of the seam, so that it ${fault.effect()}."
    )

    fun cutBack(at: Int) = Rung(
        MendKind.RIDER_SHRUNK,
        with(rider.copy(length = HALF, at = at)),
        "$name was cut back to the half of the seam that lies away from the words, so that it ${fault.effect()}."
    )

    fun fade(to: Int) = Rung(
        MendKind.RIDER_FADED,
        with(rider.copy(opacity = to)),
        "$name was made fainter, from ${rider.opacity} to $to percent opaque, so that it ${fault.effect()}."
    )

    /** The fades to each of [steps] that make the rider fainter and keep it at [MIN_OPACITY] or more. */
    fun fades(steps: List<Int>): List<Rung> = steps
        .map { it.coerceAtLeast(MIN_OPACITY) }
        .distinct()
        .filter { it < rider.opacity }
        .map { fade(it) }

    fun removal() = Rung(
        MendKind.RIDER_REMOVED,
        layout.copy(riders = layout.riders.filterIndexed { i, _ -> i != index }),
        "$name was taken out because it ${fault.persists()}.",
        claim = DeviceClaim(rider.kind, drawn = false)
    )
}

/** The part of the seam, in percent, that a rider placed at [at] with [length] covers. */
private fun spanOf(at: Int, length: Int): IntRange = max(0, at - length / 2)..min(WHOLE, at + length / 2)

/** The most steps one rider's list holds for one fault, the removal included: each step is a build and a measure of every size. */
internal const val MAX_RIDER_RUNGS = 8

/** What a band or a ghost is shortened to, in turn, as shares of its length, at the end of the seam away from the fault. */
private val bandShrinkFactors = listOf(0.7, 0.45)

/**
 * The steps of a band or a ghost, in the order most likely to clear, at most [MAX_RIDER_RUNGS] with the removal: one weight
 * thinner at full length, that weight slid to the nearest place away from the fault, the next weight thinner and slid in turn
 * (a rider already as thin as it goes is slid first), then at the thinnest weight shortened to 70 and to 45 percent from the end
 * of the seam away from the fault (never a band written thin: a rule line is whole or absent), and, for a fault of the words' contrast only, faded to 60. Thin at full length is tried before
 * thick at half length. A rider is never faded for the product or for the words' place: a ghost that shows through still tints it.
 */
private fun bandRungs(change: RiderChange, failing: Double?): List<Rung> {
    val rider = change.rider
    val weights = listOf(rider.weight) + RiderWeight.entries.filter { it < rider.weight }.reversed()
    val steps = mutableListOf<Rung>()

    for ((i, weight) in weights.withIndex()) {
        val at = rider.copy(weight = weight)

        if (i > 0)
            steps += change.thin(weight)

        if (i > 0 || weights.size == 1)
            change.slideAway(at, failing)?.let { steps += it }
    }

    val thinnest = rider.copy(weight = weights.last())
    // A band of the thin weight is a rule line: drawn along its whole seam or not at all, so it is slid and faded but never shortened.
    val rule = rider.kind == RiderKind.BAND && rider.weight == RiderWeight.THIN

    if (!rule)
        steps += bandShrinkFactors
            .map { (rider.length * it).roundToInt().coerceAtLeast(MIN_RIDER_LENGTH) }
            .distinct()
            .filter { it < rider.length }
            .map { change.shortenAway(thinnest, it, failing) }

    if (change.fault == LadderFault.WORDS)
        steps += change.fades(listOf(BAND_FADE_FOR_COVER))

    return steps.take(MAX_RIDER_RUNGS - 1)
}

/** The steps of an outline: slide to the nearest places, shorten, fade; an outline is a hairline, so it is never thinned. */
private fun outlineRungs(change: RiderChange, failing: Double?): List<Rung> {
    val rider = change.rider
    val away = failing?.let { it * WHOLE }
    val slides = slidePlaces
        .filter { it != rider.at && spanOf(it, rider.length) != spanOf(rider.at, rider.length) }
        .sortedWith(compareBy({ abs(it - rider.at) }, { -abs(it - (away ?: rider.at.toDouble())) }))
        .take(OUTLINE_SLIDES)
        .map { change.slide(it) }
    val shortened = shrinkFactors
        .map { (rider.length * it).roundToInt().coerceAtLeast(MIN_RIDER_LENGTH) }
        .distinct()
        .filter { it < rider.length }
        .map { change.shorten(it) }
    val fades = if (change.fault == LadderFault.WORDS) change.fades(fadeSteps) else emptyList()

    return (slides + shortened + fades).take(MAX_RIDER_RUNGS - 1)
}

/** The steps of an echo or dots: fade to the floor, then cut back to the half of the seam away from the words. */
private fun behindRungs(change: RiderChange, failing: Double?): List<Rung> {
    if (change.fault != LadderFault.WORDS)
        return emptyList()

    val rider = change.rider
    val at = if ((failing ?: 0.0) >= 0.5) QUARTER else THREE_QUARTERS
    val halved = spanOf(at, HALF) != spanOf(rider.at, rider.length) && rider.length > HALF

    return change.fades(paleSteps) + listOfNotNull(change.cutBack(at).takeIf { halved })
}

/**
 * The places in the list of the riders of the shape [shape] of [accepted] whose layers the built document does not hold
 * at any size of the shape: the builder left them out (the band's cap, or a rider that gave way to the product). A size
 * that does not build says nothing; none is found when no size builds.
 */
internal fun absentRiders(job: PictureJob, accepted: AcceptedPlan, shape: AspectClass): List<Int> {
    val layout = accepted.plan.layouts[shape] ?: return emptyList()
    val content = job.content.copy(hero = heroAssetOf(job.content, job.pictures))
    val documents = job.sizesOf(accepted.template, shape).mapNotNull { builtFor(accepted.template, it, content, job.tokens, job.fonts) }

    if (documents.isEmpty())
        return emptyList()

    return layout.riders.indices.filter { index ->
        documents.none { document -> document.layers.any { it.slot?.startsWith("rider-${index + 1}-") == true } }
    }
}

/**
 * The steps that take the riders at the places [absent] out of [layout] one after the other, the last first so that the
 * places keep their numbers in the sentences: each says that the layout draws nothing of the rider, so the plan then says
 * what is drawn. Each step carries the layout the one before left, so the last step's layout has them all out.
 */
internal fun absentRiderRungs(shape: AspectClass, layout: ShapeLayout, absent: List<Int>): List<Rung> {
    val steps = mutableListOf<Rung>()
    var left = layout

    for (index in absent.sortedDescending()) {
        val rider = left.riders[index]
        left = left.copy(riders = left.riders.filterIndexed { i, _ -> i != index })
        steps += Rung(
            MendKind.RIDER_REMOVED,
            left,
            "${shape.word}: rider ${index + 1}, the ${rider.kind.name.lowercase()}, was taken out of the plan because the layout draws nothing of it, so that the plan says what is drawn.",
            claim = DeviceClaim(rider.kind, drawn = false)
        )
    }

    return steps
}
