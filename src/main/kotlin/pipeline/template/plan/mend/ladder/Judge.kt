package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.laysAnew
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind

/** A fault of a device that a finding names: what is wrong and which device it is. */
internal typealias Named = Pair<LadderFault, LadderDevice>

/** A step that was kept: the [rung] that was taken, the plan [accepted] that has it and the [after] findings of the shape's sizes. */
internal class Kept(
    val rung: Rung,
    val accepted: AcceptedPlan,
    val after: List<Finding>
)

/**
 * What a step of one shape is judged by: the shape is built and measured again with the step in the plan ([fit] sets zoom
 * and focus of the plan, [measure] gives the faults the picture rules find in its sizes), and the step is kept when the plan
 * with it passes the written rules and compiles, the fault it is meant to mend is gone, no kind of fault that the shape
 * did not have before ([kinds]) has come in, the step does not leave out of the build a rider that was drawn (the build leaves a device out where it cannot be shown to
 * read, so the fault would be gone with the device, and only the step that takes the device out may say so), and, for a step that changes the picture's window, the fit lays no window of the
 * shape anew (a window that the fit replaces by the laws' window did not hold by itself, and the step's sentence would tell of a
 * window the design does not have). A step that leaves the window as it is says nothing of it: a relay of the plan as it stood
 * is not the step's, and the mend that refits the plan tells it.
 */
internal class Judge(
    private val shape: AspectClass,
    private val kinds: Set<Kind>,
    private val fit: (AcceptedPlan) -> FittedPlan,
    private val measure: (AcceptedPlan) -> List<Finding>,
    private val absent: (AcceptedPlan) -> List<Int> = { emptyList() }
) {

    /**
     * The first of [rungs], in their order, that [keep] keeps on [plan]; null when none is. With a [named] fault the step
     * must also clear it.
     */
    fun firstKept(plan: AcceptedPlan, rungs: List<Rung>, named: Named? = null): Kept? = rungs.firstNotNullOfOrNull { keep(plan, it, named) }

    /**
     * [rung] tried on [plan]. With a [named] fault the step must also clear it: no finding of the sizes names that device
     * for that fault any more (a device that was taken out names nothing, and a rider that is left out of the plan is not
     * named by its old number).
     */
    fun keep(plan: AcceptedPlan, rung: Rung, named: Named? = null): Kept? {
        val accepted = acceptedOrNull(plan.plan.with(shape, rung.layout), plan) ?: return null
        val fitting = fit(accepted)

        if (fitting.laysAnew(shape) && rung.layout.picture?.area != plan.plan.layouts[shape]?.picture?.area)
            return null

        val fitted = fitting.accepted
        val after = measure(fitted)
        val gone = rung.kind == MendKind.RIDER_REMOVED || rung.kind == MendKind.PANEL_REMOVED || rung.kind == MendKind.BADGE_REMOVED
        val remains = named != null && !gone && after.any { it.kind.ladderFault == named.first && named.second in devicesOf(it.sentence, rung.layout) }
        val fresh = after.any { it.kind !in kinds }

        if (remains || fresh || (!gone && leavesOut(plan, fitted)))
            return null

        return Kept(rung, fitted, after)
    }

    /**
     * Whether [fitted] holds a rider the builder leaves out at every size that [plan] still drew: a step that made it so did not mend the fault, it hid the device (the build
     * leaves out a device it cannot show to read), and the plan would say a device is drawn that is not. The step that takes the device out says so.
     */
    private fun leavesOut(plan: AcceptedPlan, fitted: AcceptedPlan): Boolean {
        val left = absent(fitted)

        return left.isNotEmpty() && left.any { it !in absent(plan) }
    }
}
