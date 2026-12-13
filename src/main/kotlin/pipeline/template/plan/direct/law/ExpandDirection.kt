package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderReadsOn
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.skeletonOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/**
 * The notes about the whole plan: the riders an arrangement has no edge for (a swath and dots keep
 * to the corners of the frame, which need none), and what the type law changed.
 */
private fun planNotes(direction: ArtDirection): List<LawNote> = buildList {
    val others = direction.riders
    val edged = others.filter { it.kind !in paintKinds }

    if (direction.arrangement != Arrangement.SPLIT && edged.isNotEmpty())
        add(LawNote(null, "The riders ${edged.map { it.kind.directionWord() }.distinct().joinToString(", ")} are left out of every size: only a split has an edge for them to lie on."))

    if (direction.arrangement == Arrangement.SPLIT && others.any { it.kind == RiderKind.ECHO })
        add(echoNote(direction))

    addAll(typeNotes(direction.type))
    addAll(tiltNotes(direction))
}

/** The note about an echo in a split: where its rings are drawn, or that a seam that is not an arc leaves it out of every size. */
private fun echoNote(direction: ArtDirection): LawNote =
    if (riderReadsOn(RiderKind.ECHO, skeletonOf(direction)))
        LawNote(null, "The echo is written on the photograph's side in the color of the ground, at 60 to 85 percent: its rings repeat the ground into the picture, clear of the words.")
    else
        LawNote(null, "The echo is left out of every size: its rings read only on an arc seam, and on a straight or a diagonal one they are lines across the photograph.")

/**
 * The layout of [shape] under [resolved]: a split, a full photograph or an inset, in the place the photograph takes in
 * that class.
 */
private fun layoutOf(shape: AspectClass, resolved: Resolved, notes: MutableList<LawNote>): ShapeLayout {
    val direction = resolved.directionIn(shape, notes)
    val placement = resolved.placementIn(shape)

    return when (direction.arrangement) {
        Arrangement.SPLIT -> splitLayout(shape, direction, placement, notes)
        Arrangement.FULL -> fullLayoutOf(shape, resolved, notes)
        Arrangement.INSET -> insetLayout(shape, direction, placement, notes)
    }
}

/**
 * Expands an art direction into a plan with all seven layouts written, the five of the plan and the wide banner and the
 * strip, by the class laws of this package: where the photograph goes, how many cells it takes,
 * where the words, the legal line, the button, the logo and the badge go, the seam and the riders, the type law and the
 * law of the system the direction names. The plan carries the direction as the laws read it, with the system's words filled
 * in where it left a trait out. Pure: the same direction and campaign always give an equal expansion, so an equal plan and
 * an equal digest. The notes say what a law left out or changed, and why, in the order the laws made them: first the notes about the whole plan, then each class in the order
 * of the plan's shapes, the wide banner and the strip last. Where the campaign's picture is a pack shot, a photograph that
 * is the product itself, the tone of the photograph is none and a full photograph is a window beside the words
 * (PackShotLaw.kt), each with a note; the plan carries the direction as the system resolved it. Any other kind of picture,
 * and none, expands as it always did.
 */
fun expandDirection(direction: ArtDirection, campaign: DirectionCampaign): Expansion {
    val notes = mutableListOf<LawNote>()
    val resolved = resolveSystem(direction, notes).contrasted(campaign, notes).readForLocatedScene(campaign, notes)
    // The button is taken off a ground of its own color here, in the direction the plan carries, so that every later stage that lays a class again from the direction reads the role that is drawn (ButtonContrast.kt).
    val buttoned = resolved.buttonRead(campaign.colors)
    notes += planNotes(buttoned.direction)
    val read = if (campaign.pictureKind == PictureKind.PACK_SHOT) buttoned.readAsPackShot(notes) else buttoned

    val layouts = PlanLayouts(
        skyscraper = layoutOf(AspectClass.SKYSCRAPER, read, notes),
        tall = layoutOf(AspectClass.TALL, read, notes),
        portrait = layoutOf(AspectClass.PORTRAIT, read, notes),
        square = layoutOf(AspectClass.SQUARE, read, notes),
        landscape = layoutOf(AspectClass.LANDSCAPE, read, notes),
        wide = layoutOf(AspectClass.WIDE, read, notes),
        strip = layoutOf(AspectClass.STRIP, read, notes)
    ).also { it.tellButtonsTaken(resolved, campaign.colors, notes) }

    val plan = LayoutPlan(
        name = campaign.name,
        idea = campaign.idea,
        type = campaign.type,
        layouts = layouts,
        headlineAccent = headlineAccentOf(buttoned.direction.type),
        typeSet = buttoned.direction.type.set,
        direction = buttoned.direction
    )

    return Expansion(plan, notes)
}
