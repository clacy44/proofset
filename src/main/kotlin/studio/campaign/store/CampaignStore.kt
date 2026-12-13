package io.github.clacy44.creative.studio.campaign.store

import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.foldersHolding
import java.nio.file.Files

/**
 * campaigns/<id>/campaign.json. Callers that change a campaign hold [Workspace.withCampaignLock] around read and write.
 */
class CampaignStore(private val ws: Workspace) {

    fun ids(): List<String> = foldersHolding(ws.resolve("campaigns"), "campaign.json")

    fun exists(id: String): Boolean = Files.isRegularFile(ws.resolve("campaigns", id, "campaign.json"))

    fun read(id: String): Campaign? = ws.readJson<Campaign>(ws.resolve("campaigns", id, "campaign.json"))

    fun require(id: String): Campaign = read(id) ?: throw notFound("There is no campaign $id.")

    fun all(): List<Campaign> = ids().mapNotNull { read(it) }

    fun write(campaign: Campaign) = ws.writeJsonAtomic(ws.resolve("campaigns", campaign.id, "campaign.json"), campaign)

    fun delete(id: String) = ws.deleteTree(ws.campaignDir(id))
}
