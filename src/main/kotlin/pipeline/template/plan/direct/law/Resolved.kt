package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * What a direction becomes under its system: the direction with its defaults filled in, and the system's per-class placements.
 * [packShot] is true when the laws read it for a photograph that is the product itself (PackShotLaw.kt); [locatedScene] when for a scene
 * whose product is located (PictureToneLaw.kt).
 */
internal class Resolved(
    val direction: ArtDirection,
    val placements: Map<AspectClass, Placement>,
    val packShot: Boolean = false,
    val locatedScene: Boolean = false
) {

    /** Where the photograph goes in [shape]: the system's placement for the class, else the direction's own. */
    fun placementIn(shape: AspectClass): Placement = placements[shape] ?: placementOf(shape, direction.photo)

    /**
     * The direction as the layout of [shape] reads it. A disc rides the seam on the axis of its words, which is the axis of the
     * window of an upright class, and the product of a pack shot stands in the middle of that window, where the disc would lie on
     * it: so in an upright class the button of a pack shot stays in the column ([notes] says so).
     */
    fun directionIn(shape: AspectClass, notes: MutableList<LawNote>): ArtDirection {
        val asked = direction.button.place == ButtonPlace.SEAM

        if (!packShot || !asked || placementIn(shape).axis != Axis.UPRIGHT)
            return direction

        notes += LawNote(shape, "The ${shape.word} keeps the button in the column: the pack shot stands where a disc on the seam would lie.")

        return direction.copy(button = direction.button.copy(place = ButtonPlace.COLUMN))
    }
}
