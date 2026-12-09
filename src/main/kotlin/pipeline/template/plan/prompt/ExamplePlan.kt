package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where the example plan is kept: a resource that is itself proved by the tests. The model is no longer shown it in the
 * standing instructions; it is the base plan of the tests and the worked example of a request that has none of the four
 * built-in designs to show.
 */
private const val EXAMPLE_PLAN_RESOURCE = "/layouts/example-plan.json"

/** The text of the example plan, as stored. */
val examplePlanText: String by lazy {
    LayoutPlan::class.java
        .getResourceAsStream(EXAMPLE_PLAN_RESOURCE)
        ?.use { String(it.readAllBytes(), Charsets.UTF_8) }
        ?: error("the example plan $EXAMPLE_PLAN_RESOURCE is missing from the resources")
}

/** The example plan, decoded; the tests prove it passes every check and the proof. */
val examplePlan: LayoutPlan by lazy {
    when (val decoded = decodePlan(examplePlanText)) {
        is PlanResult.Ok -> decoded.value
        is PlanResult.Refused -> error("the example plan cannot be read: ${decoded.problems.joinToString(" ")}")
    }
}

/**
 * A plan as compact text for a prompt: its first line holds the name, the idea and the type, and then each of the five
 * shapes is one line of JSON, so that a plan the model reads is about a third shorter than the pretty-printed one.
 * [decodePlan] reads it back to the same plan.
 */
fun compactPlanText(plan: LayoutPlan): String = buildString {
    val name = json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(plan.name))
    val idea = json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(plan.idea))
    appendLine("{\"name\":$name,\"idea\":$idea,\"type\":\"${planTypeWord(plan.type)}\",\"layouts\":{")

    planShapes.forEachIndexed { i, shape ->
        val layout = plan.layouts[shape] ?: error("the plan has no layout for the shape")
        append("\"${shape.word}\":" + encodeShape(layout))
        append(if (i == planShapes.lastIndex) "}" + planTail(plan) + "}" else ",\n")
    }
}

/**
 * The plan-level keys after the layouts, as the plan writes them: the headline accent, the type set and the banners,
 * each only when it is not its default.
 */
private fun planTail(plan: LayoutPlan): String {
    val accent = if (plan.headlineAccent == HeadlineAccent.NONE) {
        ""
    } else {
        ",\"headlineAccent\":" + json.encodeToString(HeadlineAccent.serializer(), plan.headlineAccent)
    }

    val typeSet = if (plan.typeSet == TypeSet.CLASSIC) {
        ""
    } else {
        ",\"typeSet\":" + json.encodeToString(TypeSet.serializer(), plan.typeSet)
    }

    val banners = plan.banners?.let { ",\"banners\":" + json.encodeToString(PlanBanners.serializer(), it) } ?: ""

    return accent + typeSet + banners
}
