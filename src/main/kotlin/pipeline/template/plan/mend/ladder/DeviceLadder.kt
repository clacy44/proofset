package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.PictureMend
import io.github.clacy44.creative.pipeline.template.plan.mend.refit
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.ridesSeam

// The device ladder: the order a failing decoration goes through before a plan is refused. A rider of the
// seam, the seam's wedge, the disc and a panel of a stored plan each have steps (RiderRungs.kt, SeamRungs.kt,
// DiscRungs.kt, PanelRungs.kt, and for the logo and the badge over a product CornerRungs.kt); after each step the class is built and measured again, and the first step that mends the
// fault and brings no new kind of fault is kept. Every kept step is a mend with a sentence. Taking a device out is a mend
// and never a refusal: a plan is refused only where something that is not a device still fails.

/** The most steps the ladder keeps for one shape; the ladder stops there even when a finding is left. */
private const val MAX_KEPT_STEPS = 12

/** The kept steps that take a device out: what the ladder gave up is tried again after each, as the layout has changed. */
private val removals = setOf(MendKind.RIDER_REMOVED, MendKind.PANEL_REMOVED, MendKind.BADGE_REMOVED)

/** Where the ladder's work stands for one shape: the plan, what is left to find in the shape's sizes, and the mends made. */
private class Standing(
    var plan: AcceptedPlan,
    var findings: List<Finding>,
    val mends: MutableList<Mend>
)

/**
 * True when the plan [accepted], measured by the picture rules at every size of the job, has no kind of fault in a shape
 * that [before] (the faults of the plan as it was written) did not find in that shape: the full proof of the ladder's
 * work, run once at every size after the last step.
 */
internal fun holdsAtEverySize(job: PictureJob, before: List<Finding>, accepted: AcceptedPlan): Boolean {
    val known = before.map { it.shape to it.kind }.toSet()

    return job.findings(accepted.template).all { (it.shape to it.kind) in known }
}

/** The shapes of [plan] that have a rider or a disc, which the ladder reads from the built document even when no finding names them. */
internal fun shapesWithDevices(plan: LayoutPlan): List<AspectClass> =
    planShapes.filter { shape -> plan.layouts[shape]?.let { it.riders.isNotEmpty() || it.ridesSeam() } == true }

/**
 * The corrections of the devices of [shape] in [current], tried in the order the ladder sets: first what the built
 * document shows (a rider the builder left out is taken out of the plan, a disc that does not stand on the seam returns to
 * the text column), then, for each finding of [findings] (the faults of the shape's sizes) that names a device, the steps
 * of that device. The class's sizes are built and measured again after every step that is tried. Null when nothing was
 * changed. The plan's layout is edited for [shape] only: the direction, the seam's place and every other shape are as they
 * were.
 */
internal fun mendDevices(job: PictureJob, current: AcceptedPlan, shape: AspectClass, findings: List<Finding>): PictureMend? {
    val sizes = job.sizesOf(current.template, shape)
    val judge = Judge(
        shape = shape,
        kinds = findings.map { it.kind }.toSet(),
        fit = { job.refit(it, sizes) },
        measure = { job.findings(it.template, sizes) },
        absent = { absentRiders(job, it, shape) }
    )
    val standing = Standing(current, findings, mutableListOf())

    dropAbsentRiders(job, standing, shape, sizes)
    returnDisc(job, standing, shape, judge)

    val gaveUp = mutableSetOf<Named>()
    repeat(MAX_KEPT_STEPS) {
        val layout = checkNotNull(standing.plan.plan.layouts[shape])
        val named = standing.findings.firstNotNullOfOrNull { nameOf(it, layout, gaveUp) } ?: return resultOf(standing)

        val kept = judge.firstKept(standing.plan, stepsFor(shape, layout, named), named)

        if (kept == null)
            gaveUp += named
        else {
            standing.plan = kept.accepted
            standing.findings = kept.after
            standing.mends += Mend(shape, kept.rung.kind, kept.rung.sentence, kept.rung.claim)

            if (kept.rung.kind in removals)
                gaveUp.clear()
        }
    }

    return resultOf(standing)
}

private fun resultOf(standing: Standing): PictureMend? =
    if (standing.mends.isEmpty()) null else PictureMend(standing.plan, standing.mends.toList())

/**
 * Takes out of the plan the riders the built document does not draw at any size of the shape (the builder left them out:
 * the band cap, or a rider that gave way to the product), so that the plan says what is drawn. Nothing is measured again
 * but the findings, which name the riders by their place in the list.
 */
private fun dropAbsentRiders(job: PictureJob, standing: Standing, shape: AspectClass, sizes: List<Format>) {
    val layout = checkNotNull(standing.plan.plan.layouts[shape])
    val rungs = absentRiderRungs(shape, layout, absentRiders(job, standing.plan, shape))
    val last = rungs.lastOrNull() ?: return
    val accepted = acceptedOrNull(standing.plan.plan.with(shape, last.layout), standing.plan) ?: return

    standing.plan = accepted
    standing.findings = job.findings(accepted.template, sizes)
    standing.mends += rungs.map { Mend(shape, it.kind, it.sentence, it.claim) }
}

/** Returns the button to the text column when the plan asks for a disc and the document does not stand it on the seam. */
private fun returnDisc(job: PictureJob, standing: Standing, shape: AspectClass, judge: Judge) {
    if (!discOffSeam(job, standing.plan, shape))
        return

    val layout = checkNotNull(standing.plan.plan.layouts[shape])
    val rung = discRung(shape, layout) ?: return
    val kept = judge.keep(standing.plan, rung) ?: return

    standing.plan = kept.accepted
    standing.findings = kept.after
    standing.mends += Mend(shape, rung.kind, rung.sentence, rung.claim)
}

/** The fault and the first device [finding] names that the ladder has not given up for that fault; null when it is not a device's. */
private fun nameOf(finding: Finding, layout: ShapeLayout, gaveUp: Set<Named>): Named? {
    val fault = finding.kind.ladderFault ?: return null

    return devicesOf(finding.sentence, layout).map { fault to it }.firstOrNull { it !in gaveUp }
}

/** The steps for the device and the fault [named] in [layout], in the order of the ladder. */
private fun stepsFor(shape: AspectClass, layout: ShapeLayout, named: Named): List<Rung> {
    val (fault, device) = named
    val away = awayArea(layout, fault)

    return when (device) {
        is LadderDevice.RiderAt -> riderRungs(shape, layout, device.index, fault, alongTheSeam(layout, away))
        is LadderDevice.Wedge -> wedgeRungs(shape, layout, fault)
        is LadderDevice.PanelAt -> panelRungs(shape, layout, device.index, fault, away)
        LadderDevice.Logo -> logoRungs(shape, layout, fault)
        LadderDevice.BadgeLayer -> badgeRungs(shape, layout, fault)
    }
}

/** The place a device is slid away from first: the words for a fault of the words, the picture's window for the product. */
private fun awayArea(layout: ShapeLayout, fault: LadderFault): Area? =
    if (fault == LadderFault.WORDS) layout.text.area else layout.picture?.area

/**
 * Where along the seam, from 0 to 1, [area] lies, in the order the builder draws the seam in (from the left, or from the
 * top); null when [area] is null or the shape has no picture.
 */
private fun alongTheSeam(layout: ShapeLayout, area: Area?): Double? {
    val window = layout.picture?.area ?: return null

    if (area == null)
        return null

    val upright = window.x > 0 || window.x + window.w < GRID
    val center = if (upright) area.y + area.h / 2.0 else area.x + area.w / 2.0

    return center / GRID
}
