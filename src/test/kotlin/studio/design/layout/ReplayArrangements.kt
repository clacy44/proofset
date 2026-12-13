package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.plan.variety.SizePrint
import io.github.clacy44.creative.pipeline.template.plan.variety.sharedSizes
import io.github.clacy44.creative.pipeline.template.plan.variety.sizePrintOf
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.Job
import kotlinx.serialization.json.jsonPrimitive

/**
 * One line for each pair of the designs that [job] saved for [campaign], written to [text]: at how many of the sizes the two are one arrangement, and which sizes. Before them, the sentence for the card of each design that has one. Each design is read as the
 * studio builds it for the first product in the first language, at every size of the campaign. A measure for a reader of the replay's report, which asserts nothing.
 */
internal suspend fun arrangementTable(app: StudioApp, campaign: Campaign, job: Job, text: StringBuilder) {
    val locale = campaign.copy.keys.firstOrNull() ?: "en"
    val product = campaign.brief.products.firstOrNull() ?: return
    val prints = mutableMapOf<String, Map<String, SizePrint>>()

    for (saved in job.events("layoutSaved")) {
        val data = checkNotNull(saved.data)
        val layout = data.getValue("layoutId").jsonPrimitive.content
        val name = data.getValue("name").jsonPrimitive.content

        (app.layouts.lookup(layout) as? LayoutLookup.Found)?.layout?.provenance?.arrangementNote?.let { text.appendLine("arrangement note of $name: $it") }

        prints[name] = builtInFormats().filter { it.id in campaign.formatIds }.mapNotNull { format ->
            val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
            val built = app.documentBuilder.freshDocument(campaign, key, layout, allowCandidate = true) as? BuildResult.Built

            built?.let { format.id to sizePrintOf(it.document) }
        }.toMap()
    }

    val designs = prints.keys.toList()

    for (first in designs.indices)
        for (second in first + 1 until designs.size) {
            val one = prints.getValue(designs[first])
            val other = prints.getValue(designs[second])

            text.appendLine("arrangements shared: ${designs[first]} / ${designs[second]}: ${sharedSizes(one, other).size} of ${one.keys.count { it in other }} (${sharedSizes(one, other).joinToString(", ")})")
        }
}
