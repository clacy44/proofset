package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.briefIssues
import io.github.clacy44.creative.pipeline.model.parseBrief
import io.github.clacy44.creative.pipeline.model.validateBrief
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.workspace.Workspace
import kotlinx.serialization.json.Json

/**
 * Prints like the examples' brief.json; aspectRatios is a default and so is left out (the plain Json does not encode
 * defaults).
 */
private val briefJson = Json { prettyPrint = true }

/** F.3: the campaign as the pipeline's brief. The campaign id is the brief's campaignId. */
fun toBrief(campaign: Campaign) = Brief(
    campaignId = campaign.id,
    market = campaign.brief.market,
    audience = campaign.brief.audience,
    message = campaign.brief.message,
    translations = campaign.brief.translations,
    products = campaign.brief.products
)

/** The pipeline's own validation and wording; empty means the campaign can be produced. */
fun briefProblems(campaign: Campaign): List<String> = validateBrief(toBrief(campaign))

/** The same problems, in the same order and with the same sentences, each with its field and kind. */
fun briefIssues(campaign: Campaign): List<InputProblem> = briefIssues(toBrief(campaign))

/** The brief as the pipeline reads it from disk (one JSON text), or null while the campaign is incomplete. */
fun briefText(campaign: Campaign): String? =
    if (briefProblems(campaign).isEmpty()) briefJson.encodeToString(Brief.serializer(), toBrief(campaign)) else null

/**
 * Writes campaigns/<id>/brief.json, but only when [briefProblems] is empty: the text is re-read with parseBrief as a
 * guard, then written atomically. An invalid campaign keeps its previous brief.json, or has none.
 */
fun writeBriefFile(campaign: Campaign, ws: Workspace) {
    val text = briefText(campaign) ?: return

    val reread = parseBrief(text)
    check(reread == toBrief(campaign)) { "the brief written for ${campaign.id} does not read back the same" }

    ws.writeJsonAtomic(
        path = ws.resolve("campaigns", campaign.id, "brief.json"),
        value = reread,
        serializer = Brief.serializer(),
        json = briefJson
    )
}
