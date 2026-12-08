package io.github.clacy44.creative.studio.picture.model

import io.github.clacy44.creative.studio.review.model.ReviewResult
import kotlinx.serialization.Serializable

/**
 * GET /api/campaigns/{cid}/prompt: the part of the prompt a person may edit, and the whole text the provider will be
 * sent.
 */
@Serializable
data class PromptSuggestion(
    val creativePrompt: String,
    val fullPrompt: String
)

/**
 * POST /api/campaigns/{cid}/generations (H.1). [shape] is "1:1", "9:16" or "16:9"; [count] is 1 to 4. [purpose] is
 * "hero" or "background", and left out it means "hero" (so a request without it is recorded exactly as it always was):
 * a "background" is an empty backdrop, made from the description and, for a provider that can use a reference
 * photograph, from [referenceAssetId] too (a provider that cannot refuses a request that has one).
 */
@Serializable
data class GenerateHeroRequest(
    val productId: String,
    val shape: String,
    val count: Int,
    val provider: String,
    val creativePrompt: String? = null,
    val referenceAssetId: String? = null,
    val purpose: String? = null
)

/**
 * POST /api/campaigns/{cid}/produce: leave a field out for "all"; [provider] left out means the first provider that is
 * available, else the placeholder, and it is the picture provider only: it has no effect on whether or how a design is
 * made. [design] says what a campaign that the model designs does: absent or "auto" asks the model for a design when
 * the campaign has none made yet, "new" asks for another (409 standard_design for a campaign that uses a standard
 * design), and "keep" builds with the campaign's current design and never asks the model.
 */
@Serializable
data class ProduceRequest(
    val productIds: List<String>? = null,
    val formatIds: List<String>? = null,
    val provider: String? = null,
    val design: String? = null
)

/** The 202 answer of generations and produce: the job to watch. */
@Serializable
data class JobStarted(val jobId: String)

/** POST /api/campaigns/{cid}/review: leave [keys] out to review every creative that exists. */
@Serializable
data class ReviewCampaignRequest(val keys: List<String>? = null)

/**
 * The answer of POST and GET .../review on a campaign: the results themselves (each with its stale flag and approval),
 * in key order.
 */
@Serializable
data class ReviewCampaignResponse(val results: List<ReviewResult>)

/** POST D/approval: the revision the person looked at, and an optional note. */
@Serializable
data class ApprovalRequest(
    val revision: Long,
    val note: String? = null
)
