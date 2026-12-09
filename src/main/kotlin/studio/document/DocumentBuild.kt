package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.contentOverrides
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.Failed
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.library.templateFor
import io.github.clacy44.creative.studio.document.model.KeepOverrides
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.production.withSplit
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the template makes now for [key], from the campaign's words and its chosen hero (C.4, C.9), before it is merged
 * with anything saved. Throws 404 when the product, format or locale is not part of the campaign and 400 for a template
 * that does not exist (a made layout that is only a candidate is a 409 unless [allowCandidate], which a preview sets).
 * The words a person wrote into [words] (the text of a layer that is one of its overrides) are the words the columns
 * are laid out for, as they are the words drawn.
 */
suspend fun StudioApp.freshDocument(
    campaign: Campaign,
    key: DocKey,
    templateId: String,
    allowCandidate: Boolean = false,
    words: CreativeDocument? = null
): BuildResult {
    val product = campaign.brief.products.firstOrNull { it.id == key.productId } ?: throw notFound("There is no product \"${key.productId}\" in this campaign.")
    val message = localizedMessages(toBrief(campaign))[key.locale] ?: throw notFound("This campaign has no \"${key.locale}\" version.")
    val format = if (key.formatId in campaign.formatIds) formats.find(key.formatId) else null
    format ?: throw notFound("\"${key.formatId}\" is not one of this campaign's formats.")
    val template = withContext(Dispatchers.IO) { templateFor(templateId, campaign.brandId, allowCandidate) }
    val brand = renderContexts.forBrand(campaign.brandId)
    // A product shown as a product and a backdrop needs no photograph; its backdrop stands in the hero's place, as it
    // does in a production run.
    val split = assets.splitPictures(campaign, product.id)
    val content = campaignContent(campaign, product, key.locale, message, brand.kit.brand.adCopy).copy(hero = campaign.media[product.id]?.heroAssetId ?: split?.second).withSplit(split)
    return buildDocument(template, format, if (words == null) content else content.withWordsOf(words), brand.tokens, brand.fonts)
}

/** The text of a layer that has words of its own: a text or a button. */
internal fun Layer.words(): String? = when (this) {
    is TextLayer -> text
    is CtaLayer -> text
    else -> null
}

/**
 * The words of the five slots that have words of their own in [document], by slot: what a save that changes them has to lay
 * the columns out for.
 */
internal fun wordsOf(document: CreativeDocument): Map<String, String?> =
    document.layers.filter { it.slot in wordSlots }.associate { it.slot!! to it.words() }

private val wordSlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")

/**
 * [this] with the words a person wrote into [document] in place of the campaign's, for the slots that have words in the
 * campaign: a slot layer whose text is one of its overrides draws those words, so the column is laid out for them.
 * Words that are blank stay the campaign's, and a slot the campaign leaves out stays out.
 */
private fun CreativeContent.withWordsOf(document: CreativeDocument): CreativeContent {
    fun written(slot: String, campaign: String?): String? =
        if (campaign == null) null else document.layers.firstOrNull { it.slot == slot && "text" in it.overrides }?.words()?.trim()?.takeIf { it.isNotEmpty() } ?: campaign
    return copy(
        headline = written("headline", headline) ?: headline,
        eyebrow = written("eyebrow", eyebrow),
        subheadline = written("subheadline", subheadline),
        cta = written("cta", cta),
        legal = written("legal", legal)
    )
}

/**
 * [document] with its text columns laid out again for the words it holds: what the template makes of those words, merged
 * with what the person changed by hand, so a box moved or resized by hand stays where the person put it. The design is
 * the one the creative was built with. A creative that no template built, a design that is gone or a layout that fails
 * for the words is returned as it is: the review then says what is wrong.
 */
suspend fun StudioApp.restackedDocument(campaign: Campaign, key: DocKey, document: CreativeDocument): CreativeDocument {
    val origin = document.origin ?: return document
    val fresh = try {
        freshDocument(campaign, key, origin.templateId, allowCandidate = true, words = document)
    } catch (_: ApiException) {
        return document
    }
    if (fresh !is Built) return document
    val merged = mergeRebuild(fresh.document, document)
    return normalize(
        merged.copy(origin = merged.origin?.copy(templateOverridden = origin.templateOverridden)),
        renderContexts.forBrand(campaign.brandId).context(key.locale)
    )
}

/**
 * [key] spelled as the campaign spells its locale. A locale is accepted in any letter case, but a creative has one
 * spelling (its file name, its review and its approval are keyed by it); a locale the campaign does not have is a 404.
 */
fun StudioApp.canonicalKey(campaignId: String, key: DocKey): DocKey = canonicalKey(campaigns.require(campaignId), key)

fun StudioApp.canonicalKey(campaign: Campaign, key: DocKey): DocKey {
    val locale = canonicalLocale(campaign, key.locale)
    return if (locale == key.locale) key else key.copy(locale = locale)
}

/**
 * The creative that [text] names in the body of a request, "productId/formatId/locale": each part is checked as the
 * routes check them, and the locale is spelled as the campaign [campaign] spells it. Text of any other form is a 400 saying
 * [notAKey].
 */
fun StudioApp.askedKey(campaign: Campaign, text: String, notAKey: String): DocKey {
    val key = DocKey.parse(text) ?: throw badRequest(notAKey)
    requireSlug("productId", key.productId); requireSlug("formatId", key.formatId); requireLocale(key.locale)
    return canonicalKey(campaign, key)
}

/**
 * [asked] spelled as the campaign spells it; a name Windows cannot create is a 400, and a locale the campaign does not
 * have is a 404.
 */
fun StudioApp.canonicalLocale(campaign: Campaign, asked: String): String {
    if (isWindowsDeviceName(asked)) throw UnsafePathException("not a plain name: \"${asked.take(40)}\"")
    return campaignViews.locales(campaign).firstOrNull { it.equals(asked, ignoreCase = true) } ?: throw notFound("This campaign has no \"$asked\" version.")
}

/** A first build: the template's output, normalized. */
suspend fun StudioApp.newDocument(campaign: Campaign, key: DocKey): BuildResult =
    when (val fresh = freshDocument(campaign, key, campaign.templateId)) {
        is Failed -> fresh
        is Built -> Built(normalize(fresh.document, renderContexts.forBrand(campaign.brandId).context(key.locale)))
    }

/**
 * [document] with only the content overrides left on its slot layers: what a different design can still use of the user's
 * edits (the merge itself does the same for a switch).
 */
private fun withContentOverridesOnly(document: CreativeDocument): CreativeDocument = document.copy(layers = document.layers.map { layer ->
    if (layer.slot == null || layer.overrides.all { it in contentOverrides }) layer else layer.withOverrides(layer.overrides.filter { it in contentOverrides }.toSet())
})

/**
 * [current] rebuilt from the template (B.4): the template's output merged with what the user changed by hand. The
 * template is [templateId] when given (and then the document keeps it from now on), else the document's own when it
 * chose one, else the campaign's. [restore] slots leave removedSlots first. A switch is decided by mergeRebuild, where
 * both documents are known: the fresh document was made by another template than the one the document was built with,
 * whether [templateId] was asked for or the campaign's template changed. A switch keeps only the content (text, lines,
 * asset) and lays the slot layers in the fresh order, because a position or a stacking set for one layout means nothing
 * in another. [keep] says which overrides survive: by default all of them for the same template and the content for a
 * switch; [KeepOverrides.CONTENT] keeps only the content either way, and [KeepOverrides.ALL] keeps every property even
 * on a switch (the order is the fresh one all the same). The result has [current]'s revision; the store adds one when
 * it is saved.
 */
suspend fun StudioApp.rebuiltDocument(
    campaign: Campaign,
    key: DocKey,
    current: CreativeDocument,
    templateId: String? = null,
    restore: Set<String> = emptySet(),
    keep: KeepOverrides? = null,
    allowCandidate: Boolean = false
): BuildResult {
    val origin = current.origin
    val own = origin?.takeIf { it.templateOverridden }?.templateId
    val design = templateId ?: own ?: campaign.templateId
    // The columns are laid out for the words the creative draws; when they do not fit that way, for the campaign's, and
    // the review says that the person's do not.
    val fresh = freshDocument(campaign, key, design, allowCandidate, words = current).takeIf { it is Built } ?: freshDocument(campaign, key, design, allowCandidate)
    if (fresh !is Built) return fresh
    val base = current.copy(removedSlots = current.removedSlots - restore).let { if (keep == KeepOverrides.CONTENT) withContentOverridesOnly(it) else it }
    val merged = mergeRebuild(fresh.document, base, keepAll = keep == KeepOverrides.ALL)
    val chosen = templateId != null || own != null
    val result = merged.copy(origin = merged.origin?.copy(templateOverridden = chosen))
    return Built(normalize(result, renderContexts.forBrand(campaign.brandId).context(key.locale)))
}
