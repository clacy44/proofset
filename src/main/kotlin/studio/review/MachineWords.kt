package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.contentOverrides
import io.github.clacy44.creative.studio.campaign.model.Campaign

/**
 * The ids of the layers of [document] whose words a model wrote and no person has confirmed or edited: the layers of
 * the slots that the campaign marks as machine-translated for the language of the creative (the machineTranslated list
 * of its copy), less any layer whose words a person changed by hand in the editor (a content override says so). This is
 * what the review checks as machine-translated; nothing else sets it.
 */
fun machineTranslatedLayers(campaign: Campaign, document: CreativeDocument): Set<String> {
    val locale = document.origin?.locale ?: return emptySet()

    val marked = campaign.copy.entries
        .firstOrNull { it.key.equals(locale, ignoreCase = true) }
        ?.value
        ?.machineTranslated
        ?.toSet()
        .orEmpty()

    if (marked.isEmpty())
        return emptySet()

    return document.layers
        .filter { it.slot in marked && it.overrides.none { name -> name in contentOverrides } }
        .map { it.id }
        .toSet()
}
