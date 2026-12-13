package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.motifsOf
import io.github.clacy44.creative.pipeline.template.plan.concept.roomyShapes
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * The sentences of the two checks that an answer is made to follow before the proof,
 * empty when it follows them or when [concept] has no stance: the assigned place ([placeProblems]) and the presence of
 * the motif ([motifPresenceProblems]). Each starts with the word of its shape, so that it is filed under it.
 */
fun varietyProblems(plan: LayoutPlan, concept: PlanConcept): List<String> =
    if (concept.stance == null) emptyList() else placeProblems(plan, concept) + motifPresenceProblems(plan, concept)

/** Where the picture lies against the words, said of the stance: "on the left of the words". */
private fun placeSentence(place: PicturePlace): String = when (place) {
    PicturePlace.TOP -> "above the words"
    PicturePlace.BOTTOM -> "below the words"
    PicturePlace.LEFT -> "on the left of the words"
    PicturePlace.RIGHT -> "on the right of the words"
    PicturePlace.FULL -> "over most of the artboard"
    PicturePlace.NONE -> "nowhere"
}

/** What the answer is told to do to put the picture where the stance asks. */
private fun placeInstruction(place: PicturePlace): String = when (place) {
    PicturePlace.TOP -> "put the picture window in the upper rows and the text area below it"
    PicturePlace.BOTTOM -> "put the picture window in the lower rows and the text area above it"
    PicturePlace.LEFT -> "put the picture window in the left columns and the text area beside it on the right"
    PicturePlace.RIGHT -> "put the picture window in the right columns and the text area beside it on the left"
    PicturePlace.FULL -> "let the picture window cover most of the artboard, with the text area over it"
    PicturePlace.NONE -> "draw a picture window"
}

/** Where the position of a candidate comes from, as the sentence tells it. */
private fun placeOrigin(concept: PlanConcept, place: PicturePlace): String = when {
    concept.system != null -> "as in its system's plan"
    place == PicturePlace.FULL && concept.family == PlanType.FULLBLEED -> "its family"
    else -> "its position"
}

/**
 * The assigned-place check: in square, portrait and landscape the picture lies where the
 * stance of [concept] puts it (the stance of a candidate that carries a system holds the system plan's own places). One
 * sentence for each shape where it does not, naming where it is asked to lie and where the answer puts it, and how to
 * move it. Nothing for a concept with no stance, and nothing for a shape in which the stance names no picture.
 */
fun placeProblems(plan: LayoutPlan, concept: PlanConcept): List<String> {
    val stance = concept.stance ?: return emptyList()

    return roomyShapes.mapNotNull { shape ->
        val layout = plan.layouts[shape] ?: return@mapNotNull null
        val asked = stance.place.getValue(shape)
        val written = placeOf(layout.picture, layout.text.area)

        if (asked == PicturePlace.NONE || written == asked)
            return@mapNotNull null

        val origin = placeOrigin(concept, asked)

        "${shape.word} layout: this candidate's picture is ${placeSentence(asked)} ($origin); the answer puts it ${placeSentence(written)}; ${placeInstruction(asked)}."
    }
}

/** How many panels of [layout] are of [motif], the framed picture mask counting as one for the frames. */
private fun panelsOf(layout: ShapeLayout, motif: PlanMotif): Int {
    val framed = motif == PlanMotif.FRAMES && layout.picture?.mask == PictureMask.FRAMED

    return layout.panels.count { motif in motifsOf(it.shape) } + if (framed) 1 else 0
}

/**
 * The motif-present check: each of square, portrait and landscape has at least one panel of
 * the motif of [concept] (or the framed picture mask for the frames); the quiet motif asks for none. One sentence for
 * each shape that has none, naming the words that would do. This is the presence half of the motif check that is not
 * called ([axisProblems]), with one panel asked for instead of two.
 */
fun motifPresenceProblems(plan: LayoutPlan, concept: PlanConcept): List<String> {
    val motif = concept.motif?.takeIf { it != PlanMotif.QUIET } ?: return emptyList()
    val words = wordsOfMotif(motif).joinToString(", ")
    val orMask = if (motif == PlanMotif.FRAMES) " or the framed picture mask" else ""

    return roomyShapes.mapNotNull { shape ->
        val layout = plan.layouts[shape] ?: return@mapNotNull null

        if (panelsOf(layout, motif) > 0)
            return@mapNotNull null

        "${shape.word} motif: this candidate's motif is ${motif.word}; the layout has none of its panels; add one of $words$orMask where it can cross the picture's edge."
    }
}

/** Where a picture lies, as a phrase after "the picture". */
private fun placePhrase(place: PicturePlace): String = when (place) {
    PicturePlace.TOP -> "on top"
    PicturePlace.BOTTOM -> "at the bottom"
    PicturePlace.LEFT -> "on the left"
    PicturePlace.RIGHT -> "on the right"
    PicturePlace.FULL -> "over the whole page"
    PicturePlace.NONE -> "absent"
}

private fun groundPhrase(ground: TextGround): String = if (ground == TextGround.PHOTO) "the photograph" else ground.name.lowercase()

/**
 * What the two designs have in common in [shape] among the axes that the answer draws and the studio does not set: where
 * the picture lies, the shape of its window, what the words sit on, the decoration and the picture's tone. Each of them
 * as a phrase.
 */
private fun likenessOf(mine: ClassSignature, other: ClassSignature): List<String> = listOfNotNull(
    "the picture ${placePhrase(mine.place)}".takeIf { mine.place == other.place && mine.place != PicturePlace.NONE },
    "the ${mine.mask.name.lowercase()} window".takeIf {
        mine.mask == other.mask && mine.mask != MaskClass.NONE && mine.mask != MaskClass.RECT
    },
    "the words on ${groundPhrase(mine.ground)}".takeIf { mine.ground == other.ground && mine.ground != TextGround.UNKNOWN },
    "the same decoration (${mine.devices.joinToString(" and ") { it.name.lowercase() }})".takeIf {
        mine.devices == other.devices && mine.devices.isNotEmpty()
    },
    "the picture toned ${mine.tone.name.lowercase()}".takeIf { mine.tone == other.tone && mine.tone != PictureTone.NONE }
)

/** What a candidate is told to make its own: its motif and its ground, where it has them. */
private fun ownInstruction(concept: PlanConcept): String {
    val parts = listOfNotNull(
        concept.motif?.let { "draw this candidate's motif, ${it.word}" },
        concept.ground?.let { "keep this candidate's ground, ${it.word}" }
    )

    return if (parts.isEmpty()) "change the window of the picture, the decoration and the ground under the words" else parts.joinToString(", and ")
}

/**
 * The sentences that say [mine] looks like [other], one for each of square,
 * portrait and landscape whose own distance, as a share of the whole scale, is under [floor]; when none is, one for the
 * one that is nearest. [likeness] names the design it looks like ("layout 1, which has already passed"). Each sentence
 * starts with the word of its shape, lists what the two have in common among the axes the answer draws, and tells
 * [concept]'s motif and ground. It does not name the place of the picture: the place was checked against the stance
 * before this check runs, so the answer already has it, and a system's place is its plan's own.
 */
fun closenessProblems(
    mine: PlanSignature,
    other: PlanSignature,
    likeness: String,
    floor: Double,
    concept: PlanConcept
): List<String> {
    val near = roomyShapes.filter { classDistance(mine, other, it) / DISTANCE_SCALE < floor }
    val shapes = near.ifEmpty { listOf(roomyShapes.minBy { classDistance(mine, other, it) }) }

    return shapes.map { shape ->
        val same = likenessOf(mine.classes.getValue(shape), other.classes.getValue(shape))
        val alike = if (same.isEmpty()) "much of its arrangement" else same.inWords()

        "${shape.word} layout: it looks like $likeness: $alike; make it this candidate's own: ${ownInstruction(concept)}."
    }
}
