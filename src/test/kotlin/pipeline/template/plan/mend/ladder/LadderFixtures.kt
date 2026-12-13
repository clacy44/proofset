package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape

/** The shape the ladder's fixtures are written in. */
internal val SQUARE = AspectClass.SQUARE

/** The diagonal seam of the fixtures: the sheets' lean. */
internal val diagonal = Seam(SeamShape.DIAGONAL, lean = 24)

/** The square shape of the base plan with no panel over the picture, [seam] and [riders]: the seam is the only device on the edge. */
internal fun squarePlan(seam: Seam?, riders: List<Rider>): LayoutPlan =
    basePlan.withShape(SQUARE) { it.copy(panels = it.panels.filter { panel -> !panel.overPicture }, seam = seam, riders = riders) }

/**
 * The square shape with a circle button on [area] that rides [seam]: the background panel holds the whole area, and the
 * legal line is narrowed so that it shares no cell with it. With [logo] the logo is where the fixture puts it.
 */
internal fun discPlan(area: Area, logo: PlanLogo? = null, seam: Seam = Seam(SeamShape.STRAIGHT)): LayoutPlan =
    basePlan.withShape(SQUARE) { layout ->
        layout.copy(
            panels = listOf(layout.panels.first().copy(area = Area(0, 0, 8, 12))),
            seam = seam,
            legal = layout.legal.copy(area = Area(0, 10, 5, 2)),
            button = Button(area, FillRole.ACCENT, ButtonShape.CIRCLE, ButtonIcon.NONE, straddle = true),
            logo = logo ?: layout.logo
        )
    }
