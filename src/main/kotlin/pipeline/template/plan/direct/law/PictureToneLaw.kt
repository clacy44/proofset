package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone

/**
 * [this] as the laws read it for a campaign whose picture is a scene with a located product: the photograph is in its own colors, whatever
 * tone the direction asked for, since a tone would recolor the product (a product is never covered, cut or recolored; a tone belongs to a
 * backdrop under a cut-out product and to a scene with no located product). [notes] says so when the direction asked for a tone, and the
 * plan carries the direction as read, so that every later fit lays the same photograph. Any other campaign is read as it is.
 */
internal fun Resolved.readForLocatedScene(campaign: DirectionCampaign, notes: MutableList<LawNote>): Resolved =
    if (campaign.pictureKind == PictureKind.SCENE && campaign.located) asLocatedScene(notes) else this

/** [this] as the laws read a located scene: untoned, with the flag that keeps a full photograph from being tinted instead ([notes] says it when a tone was asked). */
internal fun Resolved.asLocatedScene(notes: MutableList<LawNote>): Resolved {
    if (direction.photo.tone == PictureTone.NONE)
        return Resolved(direction, placements, packShot, locatedScene = true)

    notes += LawNote(null, "The photograph is a scene with the product in it, so its tone is written as none: the product keeps its colors.")

    return Resolved(direction.copy(photo = direction.photo.copy(tone = PictureTone.NONE)), placements, packShot, locatedScene = true)
}
