package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.workspace.UnsafePathException

/** Spells the key of a creative as its campaign spells it, and reads the key a request body names. */
class DocKeys(
    private val campaigns: CampaignStore,
    private val campaignViews: CampaignViews
) {

    /**
     * [key] spelled as the campaign spells its locale. A locale is accepted in any letter case, but a creative has one
     * spelling (its file name, its review and its approval are keyed by it); a locale the campaign does not have is a
     * 404.
     */
    fun canonicalKey(campaignId: String, key: DocKey): DocKey = canonicalKey(campaigns.require(campaignId), key)

    fun canonicalKey(campaign: Campaign, key: DocKey): DocKey {
        val locale = canonicalLocale(campaign, key.locale)
        return if (locale == key.locale) key else key.copy(locale = locale)
    }

    /**
     * The creative that [text] names in the body of a request, "productId/formatId/locale": each part is checked as the
     * routes check them, and the locale is spelled as the campaign [campaign] spells it. Text of any other form is a
     * 400 saying [notAKey].
     */
    fun askedKey(campaign: Campaign, text: String, notAKey: String): DocKey {
        val key = DocKey.parse(text) ?: throw badRequest(notAKey)
        requireSlug("productId", key.productId)
        requireSlug("formatId", key.formatId)
        requireLocale(key.locale)

        return canonicalKey(campaign, key)
    }

    /**
     * [asked] spelled as the campaign spells it; a name Windows cannot create is a 400, and a locale the campaign does
     * not have is a 404.
     */
    fun canonicalLocale(campaign: Campaign, asked: String): String {
        if (isWindowsDeviceName(asked))
            throw UnsafePathException("not a plain name: \"${asked.take(40)}\"")

        val locales = campaignViews.locales(campaign)

        return locales.firstOrNull { it.equals(asked, ignoreCase = true) } ?: throw notFound("This campaign has no \"$asked\" version.")
    }
}
