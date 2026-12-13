package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType

/** The ids of the four plan families, the words of their [PlanType]s: the ids that have a built-in plan. */
val planFamilyIds: List<String> = PlanType.entries.map { planTypeWord(it) }

/**
 * The layout plans of the four built-in families, each hand-written and kept as a resource: the plan that comes as
 * close to its family as a plan can.
 */
private val builtInPlans: Map<String, LayoutPlan> by lazy {
    planFamilyIds.associateWith { id ->
        val path = "/layouts/built-in/$id.json"
        val text = LayoutPlan::class.java.getResourceAsStream(path)?.use { String(it.readAllBytes(), Charsets.UTF_8) }
            ?: error("the built-in plan $path is missing from the resources")

        val plan = when (val decoded = decodePlan(text)) {
            is PlanResult.Ok -> decoded.value
            is PlanResult.Refused -> {
                error("the built-in plan $path cannot be read: ${decoded.problems.joinToString(" ")}")
            }
        }

        if (plan.type.name.lowercase() != id)
            error("the built-in plan $path is of the family ${plan.type.name.lowercase()}, not $id")

        plan
    }
}

/**
 * The worked plans: for each family that has a text at /layouts/worked/<family word>.json, which [read] gives (null
 * where there is none), the plan that text holds, read with the same strict reader as the built-in plans and with the
 * same failure when it cannot be read. A family with no file has no worked plan.
 */
internal fun readWorkedPlans(read: (String) -> String?): Map<PlanType, LayoutPlan> =
    PlanType.entries.mapNotNull { type ->
        val path = "/layouts/worked/${planTypeWord(type)}.json"
        val text = read(path) ?: return@mapNotNull null

        val plan = when (val decoded = decodePlan(text)) {
            is PlanResult.Ok -> decoded.value
            is PlanResult.Refused -> {
                error("the worked plan $path cannot be read: ${decoded.problems.joinToString(" ")}")
            }
        }

        if (plan.type != type)
            error("the worked plan $path is of the family ${planTypeWord(plan.type)}, not ${planTypeWord(type)}")

        type to plan
    }.toMap()

/**
 * The ids of the system plans: finished plans that each reproduce one reference design, kept at
 * /layouts/systems/<id>.json. A jar cannot list its own folder, so the ids are written here.
 */
val systemPlanIds: List<String> = listOf("red-geometric", "flash-script", "tinted-field", "calm-round")

/**
 * The system plans: for each id of [ids], the plan the text at /layouts/systems/<id>.json holds, which [read] gives (a
 * missing text is a failure, as for the built-in plans), read with the same strict reader as the built-in plans, as
 * [PlanForm.STORED] because the studio wrote them and they may carry the keys a model's answer may not, and with the
 * same failure when it cannot be read.
 */
internal fun readSystemPlans(ids: List<String> = systemPlanIds, read: (String) -> String?): Map<String, LayoutPlan> =
    ids.associateWith { id ->
        val path = "/layouts/systems/$id.json"
        val text = read(path) ?: error("the system plan $path is missing from the resources")

        when (val decoded = decodePlan(text, PlanForm.STORED)) {
            is PlanResult.Ok -> decoded.value
            is PlanResult.Refused -> {
                error("the system plan $path cannot be read: ${decoded.problems.joinToString(" ")}")
            }
        }
    }

/** The system plans of the resources, read once. */
private val systemPlans: Map<String, LayoutPlan> by lazy {
    readSystemPlans { path ->
        LayoutPlan::class.java.getResourceAsStream(path)?.use { String(it.readAllBytes(), Charsets.UTF_8) }
    }
}

/** The system plan [id], decoded; null for an id that is not in [systemPlanIds]. */
fun systemPlan(id: String): LayoutPlan? = systemPlans[id]

/** The worked plans of the resources, read once. */
private val workedPlans: Map<PlanType, LayoutPlan> by lazy {
    readWorkedPlans { path ->
        LayoutPlan::class.java.getResourceAsStream(path)?.use { String(it.readAllBytes(), Charsets.UTF_8) }
    }
}

/** The worked plan of the family [type], decoded; null for a family that has no file under /layouts/worked. */
internal fun workedPlan(type: PlanType): LayoutPlan? = workedPlans[type]

/**
 * The plan of the built-in family [id], decoded; null for an id that is not a built-in family. Compiled on its own
 * family it comes as close to the built-in as a plan can, and the tests prove that it passes every check and the proof.
 * It is a worked example for the model and the start of a request to change a standard design.
 */
fun builtInPlan(id: String): LayoutPlan? = builtInPlans[id]
