package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.contentOverrides
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.pipeline.template.layout.closerSettled
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.document.model.KeepOverrides
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.ProductOnBackdrop
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Builds the creative of a key from the template: a first build, a rebuild and a re-stack of its columns. */
class DocumentBuilder(
    private val formats: FormatStore,
    private val renderContexts: StudioRenderContexts,
    private val assets: AssetStore,
    private val layoutChoice: LayoutChoice,
    private val heroSubjects: HeroSubjects
) {

    /**
     * What the template makes now for [key], from the campaign's words and its chosen hero, before it is
     * merged with anything saved. Throws 404 when the product, format or locale is not part of the campaign and 400 for
     * a template that does not exist (a made layout that is only a candidate is a 409 unless [allowCandidate], which a
     * preview sets). The words a person wrote into [words] (the text of a layer that is one of its overrides) are the
     * words the columns are laid out for, as they are the words drawn. [split] is the product alone and its backdrop to
     * show; by default the campaign's.
     */
    suspend fun freshDocument(
        campaign: Campaign,
        key: DocKey,
        templateId: String,
        allowCandidate: Boolean = false,
        words: CreativeDocument? = null,
        split: ProductOnBackdrop? = assets.splitPictures(campaign, key.productId)
    ): BuildResult = freshBuild(campaign, key, templateId, allowCandidate, words, split, closer = true).result

    /**
     * [freshDocument] with what it was built from. With [closer] false the photograph is not drawn closer on its product (the template's crop stands), for a rebuild that settles
     * the crop on the layers it merges ([closerSettled]); the finish of that build judges against the crop that [saved] records the closer drew, where it still stands ([buildDocumentFinishedWith]),
     * so that a rebuild of an unedited creative seats the logo as the production did. Where there is no saved creative, or it is another design, photograph or window, the rebuild still builds with the closer off
     * and [closerSettled] decides the crop on the layers it merges.
     */
    private suspend fun freshBuild(
        campaign: Campaign,
        key: DocKey,
        templateId: String,
        allowCandidate: Boolean = false,
        words: CreativeDocument? = null,
        split: ProductOnBackdrop? = assets.splitPictures(campaign, key.productId),
        closer: Boolean,
        saved: CreativeDocument? = null
    ): Fresh {
        val product = campaign.brief.products.firstOrNull { it.id == key.productId } ?: throw notFound("There is no product \"${key.productId}\" in this campaign.")
        val messages = localizedMessages(toBrief(campaign))
        val message = messages[key.locale] ?: throw notFound("This campaign has no \"${key.locale}\" version.")
        val format = if (key.formatId in campaign.formatIds) formats.find(key.formatId) else null
        format ?: throw notFound("\"${key.formatId}\" is not one of this campaign's formats.")

        val template = withContext(Dispatchers.IO) {
            layoutChoice.templateFor(templateId, campaign.brandId, allowCandidate)
        }
        val brand = renderContexts.forBrand(campaign.brandId)

        val content = drawnContent(campaign, product, key.locale, message, brand, heroSubjects, split)
        val drawnContent = if (words == null) content else content.withWordsOf(words)
        val result = buildDocumentFinishedWith(
            template = template,
            format = format,
            content = drawnContent,
            tokens = brand.tokens,
            fonts = brand.fonts,
            options = if (closer) BuildOptions() else BuildOptions().withoutCloser(),
            saved = saved.takeIf { !closer }
        )

        return Fresh(result, template, format, drawnContent)
    }

    /**
     * [document] with its text columns laid out again for the words it holds: what the template makes of those words,
     * merged with what the person changed by hand, so a box moved or resized by hand stays where the person put it. The
     * design is the one the creative was built with. A creative that no template built, a design that is gone or a
     * layout that fails for the words is returned as it is: the review then says what is wrong. The photograph keeps the
     * crop it was saved with where that crop still stands clear on the merged layers ([closerSettled]), so words that
     * the picture does not touch never move it.
     */
    suspend fun restackedDocument(campaign: Campaign, key: DocKey, document: CreativeDocument): CreativeDocument {
        val origin = document.origin ?: return document

        val fresh = try {
            freshBuild(
                campaign = campaign,
                key = key,
                templateId = origin.templateId,
                allowCandidate = true,
                words = document,
                closer = false,
                saved = document
            )
        } catch (_: ApiException) {
            return document
        }

        val built = fresh.result as? BuildResult.Built ?: return document

        val merged = closerSettled(fresh.template, fresh.format, fresh.content, mergeRebuild(built.document, document), saved = document)
        val rewritten = merged.copy(origin = merged.origin?.copy(templateOverridden = origin.templateOverridden))
        val renderContext = renderContexts.forBrand(campaign.brandId).context(key.locale)

        return normalize(rewritten, renderContext)
    }

    /** A first build: the template's output, normalized. */
    suspend fun newDocument(campaign: Campaign, key: DocKey): BuildResult =
        when (val fresh = freshDocument(campaign, key, campaign.templateId)) {
            is BuildResult.Failed -> fresh
            is BuildResult.Built -> {
                val renderContext = renderContexts.forBrand(campaign.brandId).context(key.locale)
                BuildResult.Built(normalize(fresh.document, renderContext))
            }
        }

    /**
     * [current] rebuilt from the template: the template's output merged with what the user changed by hand. The
     * template is [templateId] when given (and then the document keeps it from now on), else the document's own when it
     * chose one, else the campaign's. [restore] slots leave removedSlots first. A switch is decided by mergeRebuild,
     * where both documents are known: the fresh document was made by another template than the one the document was
     * built with, whether [templateId] was asked for or the campaign's template changed. A switch keeps only the
     * content (text, lines, asset) and lays the slot layers in the fresh order, because a position or a stacking set
     * for one layout means nothing in another. [keep] says which overrides survive: by default all of them for the same
     * template and the content for a switch; [KeepOverrides.CONTENT] keeps only the content either way, and
     * [KeepOverrides.ALL] keeps every property even on a switch (the order is the fresh one all the same). The result
     * has [current]'s revision; the store adds one when it is saved. [split] is the product alone and its backdrop to show;
     * by default the campaign's.
     */
    suspend fun rebuiltDocument(
        campaign: Campaign,
        key: DocKey,
        current: CreativeDocument,
        templateId: String? = null,
        restore: Set<String> = emptySet(),
        keep: KeepOverrides? = null,
        allowCandidate: Boolean = false,
        split: ProductOnBackdrop? = assets.splitPictures(campaign, key.productId)
    ): BuildResult {
        val origin = current.origin
        val own = origin?.takeIf { it.templateOverridden }?.templateId
        val design = templateId ?: own ?: campaign.templateId

        // The columns are laid out for the words the creative draws; when they do not fit that way, for the campaign's,
        // and the review says that the person's do not.
        val kept = current.takeIf { keep != KeepOverrides.CONTENT }
        val forWords = freshBuild(
            campaign = campaign,
            key = key,
            templateId = design,
            allowCandidate = allowCandidate,
            words = current,
            split = split,
            closer = false,
            saved = kept
        )
        val fresh = forWords.takeIf { it.result is BuildResult.Built } ?: freshBuild(
            campaign = campaign,
            key = key,
            templateId = design,
            allowCandidate = allowCandidate,
            split = split,
            closer = false,
            saved = kept
        )
        val built = fresh.result as? BuildResult.Built ?: return fresh.result

        val restored = current.copy(removedSlots = current.removedSlots - restore)
        val base = if (keep == KeepOverrides.CONTENT) withContentOverridesOnly(restored) else restored
        val rebuilt = mergeRebuild(built.document, base, keepAll = keep == KeepOverrides.ALL)
        val merged = closerSettled(fresh.template, fresh.format, fresh.content, rebuilt, saved = if (keep == KeepOverrides.CONTENT) null else restored)
        val chosen = templateId != null || own != null
        val result = merged.copy(origin = merged.origin?.copy(templateOverridden = chosen))

        return BuildResult.Built(normalize(result, renderContexts.forBrand(campaign.brandId).context(key.locale)))
    }

    /**
     * [document] with every property handed back to the template: what the template makes for the words it holds, merged with all of [document]'s overrides (the ones a reset has cleared are gone). The
     * photograph's crop is the template's decision on the merged layers ([closerSettled] with nothing saved) unless the person's own crop override stands.
     */
    suspend fun returnedDocument(campaign: Campaign, key: DocKey, templateId: String, document: CreativeDocument): BuildResult {
        val fresh = freshBuild(campaign = campaign, key = key, templateId = templateId, words = document, closer = false)
        val built = fresh.result as? BuildResult.Built ?: return fresh.result
        val merged = mergeRebuild(fresh = built.document, current = document, keepAll = true)

        return BuildResult.Built(closerSettled(fresh.template, fresh.format, fresh.content, merged, saved = null))
    }
}

/** What a fresh build was made from: its [result], the [template] it laid out, the [format] and the [content] it drew, which the crop of a rebuild is settled against. */
private class Fresh(
    val result: BuildResult,
    val template: Template,
    val format: Format,
    val content: CreativeContent
)

/** The text of a layer that has words of its own: a text or a button. */
internal fun Layer.words(): String? = when (this) {
    is Layer.Text -> text
    is Layer.Cta -> text
    else -> null
}

/**
 * The words of the five slots that have words of their own in [document], by slot: what a save that changes them has to
 * lay the columns out for.
 */
internal fun wordsOf(document: CreativeDocument): Map<String, String?> = document.layers
    .filter { it.slot in wordSlots }
    .associate { it.slot!! to it.words() }

private val wordSlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")

/**
 * [this] with the words a person wrote into [document] in place of the campaign's, for the slots that have words in the
 * campaign: a slot layer whose text is one of its overrides draws those words, so the column is laid out for them.
 * Words that are blank stay the campaign's, and a slot the campaign leaves out stays out.
 */
private fun CreativeContent.withWordsOf(document: CreativeDocument): CreativeContent {
    fun written(slot: String, campaign: String?): String? {
        if (campaign == null)
            return null

        val layer = document.layers.firstOrNull { it.slot == slot && "text" in it.overrides }
        val typed = layer
            ?.words()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return typed ?: campaign
    }

    return copy(
        headline = written("headline", headline) ?: headline,
        eyebrow = written("eyebrow", eyebrow),
        subheadline = written("subheadline", subheadline),
        cta = written("cta", cta),
        legal = written("legal", legal)
    )
}

/**
 * [document] with only the content overrides left on its slot layers: what a different design can still use of the
 * user's edits (the merge itself does the same for a switch).
 */
private fun withContentOverridesOnly(document: CreativeDocument): CreativeDocument = document.copy(
    layers = document.layers.map { layer ->
        if (layer.slot == null || layer.overrides.all { it in contentOverrides })
            layer
        else
            layer.withOverrides(layer.overrides.filter { it in contentOverrides }.toSet())
    }
)
