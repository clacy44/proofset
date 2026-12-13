package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign

/** A band on the photograph's side of the seam, in the accent. */
internal val bandRider = Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT)

/** A straight seam, and a diagonal one at the default lean: the two splits the banner fixtures are drawn with. */
internal val straightSeam = Seam(SeamShape.STRAIGHT)
internal val diagonalSeam = Seam(SeamShape.DIAGONAL, lean = 18)

private fun ShapeLayout.photographAt(area: Area): ShapeLayout =
    copy(picture = checkNotNull(picture).copy(area = area, mask = PictureMask.NONE))

/**
 * A wide banner layout as a row of the wide table of the class laws writes it for a photograph of [cells] cells at the
 * end (the button rides under the words in the text stack): picture 12 - P, 0, P, 12; text 3, 0, 9 - P, 10;
 * legal 3, 10, 9 - P, 2; no button area of its own; the logo top left and small. The words start at column 3 because the
 * logo needs the first three columns at the smallest size, 320 by 100, where the stack of words, legal line and button
 * is 35 px tall and a column that starts at 1 allows 23. The look (ground, picture, button) is the example plan's landscape.
 */
internal fun wideRow(cells: Int, seam: Seam? = null, riders: List<Rider> = emptyList()): ShapeLayout =
    basePlan.layouts.landscape
        .copy(panels = emptyList(), badge = null, seam = seam, riders = riders)
        .photographAt(Area(12 - cells, 0, cells, 12))
        .let {
            it.copy(
                text = it.text.copy(area = Area(3, 0, 9 - cells, 10), align = TextAlign.LEFT, valign = TextValign.MIDDLE),
                legal = LegalBlock(Area(3, 10, 9 - cells, 2)),
                button = it.button.copy(area = null),
                logo = PlanLogo(LogoCorner.TOP_LEFT, LogoSize.SMALL)
            )
        }

/**
 * A strip layout as a row of the strip table, photograph at the end: picture 12 - P, 0, P, 12; text 2, 0, 4, 11; legal
 * 2, 11, 4, 1; a button of its own at 6, 1, 4, 10 (4 columns); the logo top left and small. The two cells of the
 * logo, the four of the words and the four of the button leave a photograph of 2 cells: that is the one row of 12 columns
 * that holds all four, and a [cells] of 3 draws a window that meets the button's box.
 */
internal fun stripRow(cells: Int, seam: Seam? = null, riders: List<Rider> = emptyList()): ShapeLayout =
    basePlan.layouts.landscape
        .copy(panels = emptyList(), badge = null, seam = seam, riders = riders)
        .photographAt(Area(12 - cells, 0, cells, 12))
        .let {
            it.copy(
                text = it.text.copy(area = Area(2, 0, 4, 11), align = TextAlign.LEFT, valign = TextValign.MIDDLE),
                legal = LegalBlock(Area(2, 11, 4, 1)),
                button = it.button.copy(area = Area(6, 1, 4, 10)),
                logo = PlanLogo(LogoCorner.TOP_LEFT, LogoSize.SMALL)
            )
        }

/** The example plan with the wide and strip layouts given: null leaves a banner to the family. */
internal fun LayoutPlan.withBanners(wide: ShapeLayout?, strip: ShapeLayout?): LayoutPlan =
    copy(layouts = layouts.copy(wide = wide, strip = strip))
