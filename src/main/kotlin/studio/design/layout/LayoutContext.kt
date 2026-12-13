package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.localize.BASE_LANGUAGE
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.concept.workedExampleFor
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.ExampleKind
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanPictureNote
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.prompt.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.prompt.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignCopy
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.document.drawnContent
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.production.withSplit
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What a layout is made for and proved against: one campaign with its brand kit as the renderer sees it. [proof] is the
 * campaign as the pipeline's proof wants it (the words of the first product in every language, the campaign's own
 * sizes), and [brief] says the same to the model. [photographs] is the asset id of a photograph by product id that a
 * production generated or found for a product it has none chosen for, which the designer looks at when the campaign has
 * none chosen (in memory only, never stored with the layout). [drawnContents] is the content of every creative the campaign draws, as the
 * studio builds it, by product id and language: what the sentences about a design's devices are read against.
 */
class LayoutContext(
    val campaign: Campaign,
    private val meta: BrandKitMeta,
    val proof: ProofCampaign,
    private val formats: List<Format>,
    private val locales: List<String>,
    val photographs: Map<String, String> = emptyMap(),
    val drawnContents: Map<Pair<String, String>, CreativeContent> = emptyMap()
) {

    val brandId: String get() = campaign.brandId

    /**
     * The words the picture rules build with: the campaign's copy in the language of its market, else the first
     * language the proof has.
     */
    val marketContent: CreativeContent
        get() = proof.copy[campaign.brief.market.locale] ?: proof.copy.getValue(locales.first())

    /**
     * True when the campaign marks the legal line required in any of its languages: the proof builds each language with
     * its own mark.
     */
    val legalRequired: Boolean = locales.any { campaign.copy[it]?.legalRequired == true }

    /**
     * What the model is told for the candidate that is asked for [concept] (null for none: a revision has none), number
     * [number] of [of], with the [others] of its request; [direction] is a person's wish for it, [revises] the plan of
     * the layout it changes, as stored, and [pictures] what was measured in each product's photograph. A concept brings
     * its worked example (workedExampleFor, one lookup): the studio's finished worked plan of its family, else its
     * built-in design, and [PlanBrief.exampleKind] says which; a family with neither shows the plan that shows the
     * format only.
     */
    fun brief(
        concept: PlanConcept?,
        direction: String?,
        revises: String? = null,
        others: List<PlanConcept> = emptyList(),
        number: Int = 1,
        of: Int = 1,
        pictures: List<PlanPictureNote> = emptyList()
    ): PlanBrief {
        val locale = campaign.brief.market.locale
        val words = campaign.copy[locale]?.takeIf { it.holdsWords } ?: campaign.copy[BASE_LANGUAGE]
        val worked = concept?.let { workedExampleFor(it) }
        val example = if (concept == null) null else compactPlanText(worked?.plan ?: examplePlan)
        val voice = listOf(meta.voice, meta.tone)
            .filter { it.isNotBlank() }
            .joinToString("; ")
            .takeIf { it.isNotEmpty() }
        val cta = words?.cta?.takeIf { it.isNotBlank() } ?: proof.copy[locale]?.cta ?: proof.copy[BASE_LANGUAGE]?.cta

        return PlanBrief(
            brandName = meta.name,
            voice = voice,
            tokens = proof.tokens,
            message = campaign.brief.message,
            cta = cta,
            eyebrow = words?.eyebrow,
            legalRequired = legalRequired,
            products = campaign.brief.products.map { PlanProduct(it.name, it.description) },
            audience = campaign.brief.audience,
            region = campaign.brief.market.region,
            languages = locales,
            formats = formats,
            concept = concept,
            direction = direction,
            guidelines = meta.guidelines.takeIf { it.isNotBlank() },
            objective = campaign.objective.takeIf { it.isNotBlank() },
            revises = revises,
            others = others,
            number = number,
            of = of,
            example = example,
            exampleKind = worked?.kind ?: ExampleKind.FORMAT_ONLY,
            pictures = pictures,
            badge = words?.badge.orEmpty()
        )
    }
}

/**
 * True when the entry holds a word in any of its fields: the brief form writes an empty entry for a language as soon as
 * it is added.
 */
private val CampaignCopy.holdsWords: Boolean
    get() = listOf(eyebrow, subheadline, cta, legal).any { !it.isNullOrBlank() } || badge.any { it.isNotBlank() }

/**
 * Makes the [LayoutContext] of a campaign from the stores the proof and the model's brief are drawn from. [heroSubjects] says where the product
 * is in the campaign's single photograph, so that the proof builds and clamps with the product the creatives place.
 */
class LayoutContexts(
    private val campaigns: CampaignStore,
    private val formats: FormatStore,
    private val campaignViews: CampaignViews,
    private val renderContexts: StudioRenderContexts,
    private val assets: AssetStore,
    private val heroSubjects: HeroSubjects
) {

    /**
     * The roles of the brand [brandId]'s kit whose color is light (see lightRolesOf): what a design's ground is read against.
     * 409 brand_kit_missing when there is no such kit, as [StudioRenderContexts.forBrand] says.
     */
    suspend fun lightRolesFor(brandId: String): Set<Role> = lightRolesOf(renderContexts.forBrand(brandId).tokens)

    /**
     * The context of [campaignId]: 404 when there is no such campaign, 422 when its brief is not complete (the
     * pipeline's own problems), and for a brand kit that is gone or cannot be drawn with, what every other route says
     * of that. [photographs] is [LayoutContext.photographs].
     */
    suspend fun layoutContext(campaignId: String, photographs: Map<String, String> = emptyMap()): LayoutContext {
        val campaign = campaigns.require(campaignId)
        val problems = briefIssues(campaign)

        if (problems.isNotEmpty())
            throw invalid("The creative brief is not complete, so no layout can be made yet.", problems)

        val brand = renderContexts.forBrand(campaign.brandId)
        val locales = campaignViews.locales(campaign)
        val messages = localizedMessages(toBrief(campaign))
        val product = campaign.brief.products.first()

        // A product shown as a product and a backdrop is judged as its creatives show it: the two pictures, not the
        // photograph it was cut from.
        val split = assets.splitPictures(campaign, product.id)

        // A single photograph is judged with where its product is, as the creatives draw it (DocumentBuild): the plate the proof reads is then
        // cut back from the same product box as the plate the finish draws. A designer with no photograph chosen looks at the one in [photographs].
        val hero = campaign.media[product.id]?.heroAssetId ?: photographs[product.id]
        val subject = if (split == null) withContext(Dispatchers.IO) { heroSubjects.of(brand.images, hero) } else null
        val copy = locales.associateWith { locale ->
            campaignContent(
                campaign = campaign,
                product = product,
                locale = locale,
                message = messages.getValue(locale),
                brandCopy = brand.kit.brand.adCopy
            ).copy(heroSubject = subject).withSplit(split)
        }
        val drawn = campaign.brief.products.flatMap { each ->
            val pictures = assets.splitPictures(campaign, each.id)

            locales.map { locale ->
                val content = drawnContent(campaign, each, locale, messages.getValue(locale), brand, heroSubjects, pictures, photographs[each.id])

                (each.id to locale) to content
            }
        }.toMap()
        val formats = campaign.formatIds.mapNotNull { this.formats.find(it) }
        val custom = formats.filter { it.group == FormatGroup.CUSTOM }

        return LayoutContext(
            campaign = campaign,
            meta = brand.meta,
            proof = ProofCampaign(
                tokens = brand.tokens,
                // The words of one job are measured once: every stage of its designs reads its fonts from here, so the memo goes down with them.
                fonts = brand.fonts.withTextMemo(TextMemo()),
                locales = locales,
                customFormats = custom,
                copy = copy
            ),
            formats = formats,
            locales = locales,
            photographs = photographs,
            drawnContents = drawn
        )
    }
}
