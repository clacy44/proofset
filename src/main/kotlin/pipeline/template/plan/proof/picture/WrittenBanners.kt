package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes

/**
 * True when [template] draws [shape], a wide or a strip, from a layout its plan wrote (PlanLayouts.wide, strip). A plan's
 * template (Template.virtualFrame) gives the picture of a banner the family draws a share of its own (BannerPicture), and
 * gives none to a banner the plan wrote, whose picture window the laws place; a hand-built family template draws every
 * banner itself and writes none. False for every shape that is not a banner.
 */
internal fun writesBanner(template: Template, shape: AspectClass): Boolean =
    template.virtualFrame &&
        (shape == AspectClass.WIDE || shape == AspectClass.STRIP) &&
        template.layouts[shape]?.bannerPicture == null

/**
 * The shapes the picture rules measure in [template]: the five a plan always writes, then the wide and the strip when
 * the plan wrote them ([writesBanner]), in that order. The family's banners are never measured: the plan cannot repair
 * what the family code decides.
 */
internal fun measuredShapes(template: Template): List<AspectClass> =
    planShapes + listOf(AspectClass.WIDE, AspectClass.STRIP).filter { writesBanner(template, it) }
