package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.limitRatio
import io.github.clacy44.creative.pipeline.render.color.missedRatio
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_BUTTON_CONTRAST
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.Color

private fun FillRole.role(): Role = if (this == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT

private fun FillRole.next(): FillRole = if (this == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY

/**
 * The direction with its button taken off the ground it stands on where the two are one color for this brand, when the campaign carries the brand's colors ([DirectionCampaign.colors]). The button is written in a role of the
 * brand and the ground in another, and the roles may be the same color (an accent that is the surface); the plan rules compare the roles' names only, and the picture rules refuse a button whose color has under
 * [PICTURE_MIN_BUTTON_CONTRAST] to 1 against the flat ground under its center. Where the written role's color, against the direction's ground in [colors], is under that floor, the button takes the next role in
 * the brand's order of the two a button may be filled with that reaches it; when neither does, or the brand's colors are not known, the button stays as it was written. The ground is the direction's for every class, so
 * the role is decided once and is written into the direction the plan carries: every later stage that lays a class again from the direction (the fit of the words at another count of cells, a full photograph
 * set in a window, the relays) reads the same role through [buttonOf], and the plan that is saved, the sentences ([PlanLayouts.tellButtonsTaken]) and the picture agree. The model is not asked again.
 */
internal fun Resolved.buttonRead(colors: Map<Role, Color>): Resolved {
    val taken = buttonTaken(colors) ?: return this

    return Resolved(direction.copy(button = direction.button.copy(color = taken.role)), placements, packShot, locatedScene)
}

/** The role the button takes, the role it was drawn in before and that role's ratio against the ground; null when the button stays as written. */
private class ButtonTaken(val role: FillRole, val from: FillRole, val before: Double)

private fun Resolved.buttonTaken(colors: Map<Role, Color>): ButtonTaken? {
    val ground = colors[direction.ground]
    // A button written in the ground's own role is drawn in the other one ([buttonOf]), by name: the colors are read from the role it is drawn in.
    val from = if (direction.ground.name == direction.button.color.name) direction.button.color.next() else direction.button.color
    val written = colors[from.role()]
    val taken = from.next()
    val next = colors[taken.role()]

    if (ground == null || written == null || next == null)
        return null

    val before = contrastRatio(written, ground)

    return if (before >= PICTURE_MIN_BUTTON_CONTRAST || contrastRatio(next, ground) < PICTURE_MIN_BUTTON_CONTRAST) null else ButtonTaken(taken, from, before)
}

/**
 * Says, for each class of [this] that stands its button on a flat ground (not a photograph over the whole artboard, which is its own ground), that the button was given the other role: [written] is the direction as it was before
 * [Resolved.buttonRead], which names the role and the ratio. In the order of the plan's shapes.
 */
internal fun PlanLayouts.tellButtonsTaken(written: Resolved, colors: Map<Role, Color>, notes: MutableList<LawNote>) {
    val taken = written.buttonTaken(colors) ?: return
    val wasWord = taken.from.name.lowercase()
    val groundWord = written.direction.ground.name.lowercase()

    for (shape in AspectClass.entries) {
        val layout = this[shape] ?: continue
        val window = layout.picture?.area

        if (window != null && window.w == GRID && window.h == GRID)
            continue

        notes += LawNote(
            shape,
            "The ${shape.word} gives the button the ${taken.role.name.lowercase()}: in the $wasWord it is ${missedRatio(taken.before, PICTURE_MIN_BUTTON_CONTRAST, 2)} to 1 against the $groundWord ground, under the ${limitRatio(PICTURE_MIN_BUTTON_CONTRAST, 2)} to 1 a button needs."
        )
    }
}
