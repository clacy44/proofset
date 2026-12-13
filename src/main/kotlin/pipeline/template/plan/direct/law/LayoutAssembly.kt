package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The focus a window is written with: the studio's fit chooses the real one for the photograph (PlanFit.kt). */
private val OPEN_FOCUS = PictureFocus.CENTER

/** The picture window the laws write: [area], the [mask] and [tone], and the focus and zoom the studio's fit will replace. */
internal fun windowOf(area: Area, mask: PictureMask, tone: PictureTone): Picture = Picture(area, mask, OPEN_FOCUS, MIN_ZOOM, tone)

/**
 * The layout of [shape] as the laws write it in the canonical orientation and then turn by [placement]: the ground of the
 * direction, the [panels], the [picture], the cells of [plot], the button, logo and badge, the [seam] and the [riders].
 */
internal fun layoutFrom(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    treatment: Treatment,
    picture: Picture?,
    panels: List<Panel>,
    plot: Plot,
    seam: Seam?,
    riders: List<Rider>,
    notes: MutableList<LawNote>
): ShapeLayout = ShapeLayout(
    background = direction.ground,
    panels = panels,
    picture = picture,
    text = textBlockOf(direction.type, shape, placement.axis, direction.arrangement, plot.text),
    button = buttonOf(shape, direction, treatment, plot.button, notes),
    legal = LegalBlock(plot.legal),
    logo = logoOf(shape, direction),
    badge = badgeOf(shape, direction, plot.badge, notes),
    seam = seam,
    riders = riders
).mirrored(placement).let { if (shape == AspectClass.STRIP && placement.flipColumns) it.inReadingOrder(plot, picture?.area?.w ?: STRIP_TEXT_X) else it }

/**
 * This strip, whose columns were turned for a photograph at the start, with the words, the legal line and the button in the cells of
 * [plot] again: in a strip the button follows the words in reading order, so that the picture comes first, then the words, then the
 * button, and the logo, turned to the other corner, last. Turned with the rest, the button stood between the picture and the words.
 * The words start where the picture of [cells] columns ends and the button ends where the logo's two columns begin, so that a
 * picture of one column, which the pack shot's fit may lay, leaves no gap before the words and none of the button under the logo.
 */
private fun ShapeLayout.inReadingOrder(plot: Plot, cells: Int): ShapeLayout {
    val shift = STRIP_TEXT_X - cells

    return copy(
        text = text.copy(area = plot.text.copy(x = plot.text.x - shift)),
        button = button.copy(area = plot.button?.let { it.copy(x = it.x - shift) }),
        legal = LegalBlock(plot.legal.copy(x = plot.legal.x - shift))
    )
}

/** The note for a photograph that takes [cells] cells where [wanted] were asked, so that the words keep their room. */
internal fun limitedNote(shape: AspectClass, cells: Int, wanted: Int): LawNote =
    LawNote(shape, "The ${shape.word} gives the photograph $cells cells, not $wanted, so that the words keep the room they need.")
