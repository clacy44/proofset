package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.prompt.ExampleKind
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.workedPlan

/**
 * The design that a concept shows as its worked example, and what it is: [kind] is [ExampleKind.SYSTEM_DESIGN] for the
 * plan of a system, [ExampleKind.FINISHED_DESIGN] for a worked plan and [ExampleKind.BUILT_IN_DESIGN] for a built-in
 * one.
 */
class WorkedExample(
    val plan: LayoutPlan,
    val kind: ExampleKind
)

/**
 * The design that a concept shows as its worked example: the plan of its system where it carries one, else the family's
 * worked plan (a resource under /layouts/worked, a finished design that shows what the family can do) where it has one,
 * and otherwise the family's built-in plan, or null when there is none.
 */
fun workedPlanFor(concept: PlanConcept): LayoutPlan? = workedExampleFor(concept)?.plan

/**
 * [workedPlanFor] with the worked plans given by [worked], so that the fall back to the built-in plan can be tested
 * whatever files the resources hold.
 */
internal fun workedPlanFor(concept: PlanConcept, worked: (PlanType) -> LayoutPlan?): LayoutPlan? = workedExampleFor(
    concept,
    worked
)?.plan

/**
 * The worked example of [concept] with what it is, found with one lookup: the studio decides the header of the example
 * from it, and reads no resource a second time.
 */
fun workedExampleFor(concept: PlanConcept): WorkedExample? = workedExampleFor(concept, ::workedPlan)

/** [workedExampleFor] with the worked plans given by [worked]. */
internal fun workedExampleFor(concept: PlanConcept, worked: (PlanType) -> LayoutPlan?): WorkedExample? =
    concept.system?.let { id -> systemPlan(id)?.let { WorkedExample(it, ExampleKind.SYSTEM_DESIGN) } }
        ?: worked(concept.family)?.let { WorkedExample(it, ExampleKind.FINISHED_DESIGN) }
        ?: builtInPlan(planTypeWord(concept.family))?.let { WorkedExample(it, ExampleKind.BUILT_IN_DESIGN) }
