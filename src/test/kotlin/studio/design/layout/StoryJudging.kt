package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.DesignPicture
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.LiveJob
import io.github.clacy44.creative.studio.job.model.JobKind
import kotlinx.serialization.json.JsonObject

/** A writer that is never asked: the judging of a plan sends no request. */
private object UnaskedWriter : LayoutWriter {
    override val id: String = "gemini"

    override val model: String = "unasked"

    override suspend fun write(system: String, prompt: String, pictures: List<PromptPicture>, thinking: String?, schema: AnswerSchema): LayoutReply =
        error("the judging of a plan asks no one")
}

/**
 * What the studio's judge needs to judge a plan of a brand that the seeded studio does not hold: the [design] with its corrections, the [plan] (the
 * job's context with the brand's [tokens] and the [copy] in every language, the first the market's), the [look] of the pictures, a job's context and the
 * job it reports to.
 */
internal class StoryJudging(
    val design: LayoutDesign,
    val plan: DesignPlan,
    val look: DesignLook,
    val jobContext: JobContext,
    val formats: List<Format>,
    val live: LiveJob
)

/** The judging of the plans of a campaign with [copy] (the first language is the market's) and [pictures], the studio's real corrections in place. */
internal suspend fun StudioApp.judgingOf(tokens: BrandTokens, copy: Map<String, CreativeContent>, pictures: List<LabeledFacts>): StoryJudging {
    val golden = layoutContexts.layoutContext(GOLDEN)
    val meta = renderContexts.forBrand(golden.brandId).meta
    val locales = copy.keys.toList()
    val campaign = golden.campaign.copy(brief = golden.campaign.brief.copy(market = Market("Test", locales.first())))
    val context = LayoutContext(campaign, meta, ProofCampaign(tokens, exampleFonts, locales, emptyList(), copy), builtInFormats(), locales)
    val plan = DesignPlan(context = context, writer = UnaskedWriter, count = 1, direction = null, request = GenerateLayoutsRequest(count = 1))
    val live = LiveJob("story-kept", JobKind.DESIGN_LAYOUT, GOLDEN, JsonObject(emptyMap()), "2026-12-12T00:00:00Z", jobs)
    val look = DesignLook(pictures.mapIndexed { index, labeled -> DesignPicture(index + 1, labeled.asset, labeled.facts, null) }, emptyList())
    layoutDesign.corrections = Corrections()

    return StoryJudging(layoutDesign, plan, look, JobContext(live), builtInFormats(), live)
}
