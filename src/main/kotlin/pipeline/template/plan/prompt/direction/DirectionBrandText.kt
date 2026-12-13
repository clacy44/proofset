package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.cutPromptValue
import io.github.clacy44.creative.pipeline.template.plan.prompt.describe
import io.github.clacy44.creative.pipeline.template.plan.prompt.json
import kotlinx.serialization.json.JsonPrimitive

/**
 * The most badge words the engine shows (LayoutEngine takes at most three lines), and so the most the model is told of;
 * the plain request tells the same number.
 */
private const val MAX_BADGE_WORDS = 3

/** A value of the request as the plain request writes it: trimmed, cut and written as a JSON string. */
internal fun quoted(text: String): String = json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(cutPromptValue(text)))

/**
 * The BRAND and CAMPAIGN sections of [brief], written word for word as the plain request writes them (planUserPrompt),
 * so that a candidate that is asked for a direction is told the same brand and the same campaign as one that is asked
 * for a plan. DirectionPromptTest holds the two texts equal.
 */
internal fun StringBuilder.appendBrandAndCampaign(brief: PlanBrief) {
    appendLine("BRAND")
    appendLine("name: ${quoted(brief.brandName)}")
    brief.voice?.takeIf { it.isNotBlank() }?.let { appendLine("voice: ${quoted(it)}") }
    brief.guidelines?.takeIf { it.isNotBlank() }?.let { appendLine("guidelines: ${quoted(it)}") }
    appendLine("color roles you may use, with how each one looks:")

    for (role in Role.entries) {
        val color = brief.tokens.colors[role.name.lowercase()] ?: continue
        appendLine("  ${role.name.lowercase()}: ${describe(color)}")
    }

    appendLine()

    appendLine("CAMPAIGN")
    appendLine("message: ${quoted(brief.message)}")
    brief.objective?.takeIf { it.isNotBlank() }?.let { appendLine("objective: ${quoted(it)}") }
    brief.cta?.takeIf { it.isNotBlank() }?.let { appendLine("button label: ${quoted(it)}") }
    brief.eyebrow?.takeIf { it.isNotBlank() }?.let { appendLine("eyebrow: ${quoted(it)}") }

    val badgeWords = brief.badge.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_BADGE_WORDS)
    appendLine("badge words: " + if (badgeWords.isEmpty()) "none" else badgeWords.joinToString(", ") { quoted(it) })
    appendLine("legal text is ${if (brief.legalRequired) "required" else "optional"}")
    brief.products.forEachIndexed { i, product ->
        appendLine("product ${i + 1}: ${quoted(product.name)}: ${quoted(product.description)}")
    }
    appendLine("audience: ${quoted(brief.audience)}")
    appendLine("region: ${quoted(brief.region)}")
    appendLine("languages: ${brief.languages.joinToString(", ") { quoted(it) }}")
}
