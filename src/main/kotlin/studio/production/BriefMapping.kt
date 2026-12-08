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
fun toBrief(c: Campaign) = Brief(
    campaignId = c.id,
    market = c.brief.market,
    audience = c.brief.audience,
    message = c.brief.message,
    translations = c.brief.translations,
    products = c.brief.products
)

/** The pipeline's own validation and wording; empty means the campaign can be produced. */
fun briefProblems(c: Campaign): List<String> = validateBrief(toBrief(c))

/** The same problems, in the same order and with the same sentences, each with its field and kind. */
fun briefIssues(c: Campaign): List<InputProblem> = briefIssues(toBrief(c))

/** The brief as the pipeline reads it from disk (one JSON text), or null while the campaign is incomplete. */
fun briefText(c: Campaign): String? =
    if (briefProblems(c).isEmpty()) briefJson.encodeToString(Brief.serializer(), toBrief(c)) else null

/**
 * Writes campaigns/<id>/brief.json, but only when [briefProblems] is empty: the text is re-read with parseBrief as a
 * guard, then written atomically. An invalid campaign keeps its previous brief.json, or has none.
 */
fun writeBriefFile(c: Campaign, ws: Workspace) {
    val text = briefText(c) ?: return
    val reread = parseBrief(text)
    check(reread == toBrief(c)) { "the brief written for ${c.id} does not read back the same" }
    ws.writeJsonAtomic(ws.resolve("campaigns", c.id, "brief.json"), reread, Brief.serializer(), briefJson)
}
