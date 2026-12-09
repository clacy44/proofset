package io.github.clacy44.creative.studio.campaign

import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.isLocaleTag
import io.github.clacy44.creative.studio.api.isPrefixedId
import io.github.clacy44.creative.studio.api.parameterProblem
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slugProblem
import io.github.clacy44.creative.studio.brand.routes.key
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.routes.requireBrand
import io.github.clacy44.creative.studio.design.layout.DirectionFault
import io.github.clacy44.creative.studio.design.layout.MAX_DIRECTION_LENGTH
import io.github.clacy44.creative.studio.design.layout.directionFault
import io.github.clacy44.creative.studio.design.library.LAYOUT_LEGAL_REQUIRED_SENTENCE
import io.github.clacy44.creative.studio.design.library.marksLegalRequired
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId

private const val MAX_NAME_LENGTH = 120

/** The same refusal as [requireSlug], with the field and kind attached where it is made. */
internal fun requireCampaignSlug(field: String, value: String?): String {
    val kind = slugProblem(value)
    if (kind == null && value != null) return value
    val message = parameterProblem(field, value)
    throw badRequest(message, InputProblem(field, kind ?: ProblemKind.INVALID, message))
}

/** The same refusal as [requireLocale]: [name] words the sentence, [field] and [key] say what it is about. */
private fun requireCampaignLocale(name: String, field: String, value: String, key: String?): String {
    if (isLocaleTag(value)) return value
    val message = parameterProblem(name, value)
    throw badRequest(message, InputProblem(field, ProblemKind.INVALID, message, key = key))
}

/** The one sentence about a campaign name that is blank or too long, with its kind; null when the name is fine. */
internal fun nameProblem(name: String): InputProblem? {
    val message = "A campaign needs a name of 1 to $MAX_NAME_LENGTH characters."
    return when {
        name.isBlank() -> InputProblem("name", ProblemKind.BLANK, message)
        name.length > MAX_NAME_LENGTH -> InputProblem("name", ProblemKind.TOO_LONG, message, limit = MAX_NAME_LENGTH, actual = name.length)
        else -> null
    }
}

/** A refusal with one problem: the sentence is [message] and [kind] and [field] say what it is about. */
private fun refuse(
    field: String,
    kind: ProblemKind,
    message: String,
    key: String? = null,
    limit: Int? = null,
    actual: Int? = null
): Nothing =
    throw badRequest(message, InputProblem(field, kind, message, key = key, limit = limit, actual = actual))

/**
 * The refusal of a made layout that is no choice of this campaign's brand (it does not exist, is not accepted, or is
 * another brand's): an id that names nothing.
 */
internal fun refuseUnknownTemplate(templateId: String): Nothing = refuse(
    "templateId",
    ProblemKind.UNKNOWN,
    "There is no template \"$templateId\"."
)

/**
 * A made layout was proved on the content of the campaign it was made for, and no layout passes that proof with the
 * legal line marked required, so a campaign that marks it required in any of its languages names none: the same kind of
 * refusal as an unknown template, on the field `templateId`.
 */
internal fun checkLegalLine(app: StudioApp, campaign: Campaign) {
    if (isMadeLayoutId(campaign.templateId) && app.marksLegalRequired(campaign)) refuse(
        "templateId",
        ProblemKind.INVALID,
        LAYOUT_LEGAL_REQUIRED_SENTENCE
    )
}

/**
 * Everything the server can check about a campaign without the brief being complete; a failure is a 400 naming the
 * field.
 */
internal fun checkCampaign(app: StudioApp, campaign: Campaign) {
    requireCampaignSlug("id", campaign.id)
    nameProblem(campaign.name)?.let { throw badRequest(it.message, it) }
    requireCampaignSlug("brandId", campaign.brandId)
    app.requireBrand(campaign.brandId)
    if (campaign.formatIds.isEmpty()) refuse(
        "formatIds",
        ProblemKind.TOO_FEW,
        "A campaign needs at least one format.",
        limit = 1,
        actual = 0
    )
    if (campaign.formatIds.toSet().size != campaign.formatIds.size) refuse(
        "formatIds",
        ProblemKind.DUPLICATE,
        "The formats of a campaign must not repeat."
    )
    val known = app.formats.all().map { it.id }.toSet()
    campaign.formatIds.firstOrNull { it !in known }?.let { refuse("formatIds", ProblemKind.UNKNOWN, "There is no format \"$it\".", key = it) }
    val templates = app.catalog.templates().map { it.id }
    // A layout a model or a person made is a choice once it is accepted, and only for the brand it was made for:
    // another brand's is no template.
    if (templates.isNotEmpty() && campaign.templateId !in templates + app.layoutLibrary.acceptedTemplates(campaign.brandId).map { it.id }) refuseUnknownTemplate(campaign.templateId)
    campaign.copy.keys.forEach { requireCampaignLocale("copy locale", "copy", it, key = it) }
    // A locale becomes a file name, so it must be a plain tag even while the brief is a draft; a blank one is a brief
    // problem instead.
    campaign.brief.market.locale.takeIf { it.isNotBlank() }?.let { requireCampaignLocale("locale", "market.locale", it, key = null) }
    campaign.brief.translations.keys.filter { it.isNotBlank() }.forEach { requireCampaignLocale("locale", "translations", it, key = it) }
    val productIds = campaign.brief.products.map { it.id }.toSet()
    campaign.media.forEach { (productId, media) ->
        if (productId !in productIds) refuse(
            "media",
            ProblemKind.UNKNOWN,
            "The media entry \"$productId\" is not a product of this campaign.",
            key = productId
        )
        // A product is shown as a product and a backdrop only when it has both, so a media entry never holds one
        // without the other.
        if ((media.productAssetId == null) != (media.backdropAssetId == null)) {
            refuse(
                "media",
                ProblemKind.INVALID,
                "The media entry \"$productId\" needs a product picture and a backdrop together, or neither.",
                key = productId
            )
        }
        listOfNotNull(media.heroAssetId, media.referenceAssetId, media.productAssetId, media.backdropAssetId).forEach { assetId ->
            if (!isPrefixedId(assetId, "ast")) refuse("media", ProblemKind.INVALID, parameterProblem("media asset", assetId), key = productId)
            val asset = app.assets.get(assetId) ?: refuse("media", ProblemKind.UNKNOWN, "There is no asset $assetId.", key = productId)
            if (asset.brandId != campaign.brandId) refuse("media", ProblemKind.INVALID, "The asset $assetId belongs to another brand kit.", key = productId)
        }
    }
    campaign.designDirection?.let { checkDesignDirection(app, it) }
    // Last: the languages of the campaign are read from the brief, which is checked above.
    checkLegalLine(app, campaign)
}

/**
 * The design direction is sent to the model and kept in every design made from it: at most 200 characters, one line,
 * and no key. [direction] is already trimmed.
 */
private fun checkDesignDirection(app: StudioApp, direction: String) {
    when (directionFault(direction, app.secretValues())) {
        DirectionFault.TOO_LONG -> refuse(
            "designDirection", ProblemKind.TOO_LONG, "The design direction must be at most $MAX_DIRECTION_LENGTH characters, but has ${direction.length}.",
            limit = MAX_DIRECTION_LENGTH, actual = direction.length
        )
        DirectionFault.NOT_ONE_LINE -> refuse("designDirection", ProblemKind.INVALID, "The design direction must be one line of plain text.")
        DirectionFault.HOLDS_KEY -> refuse("designDirection", ProblemKind.INVALID, "The design direction holds something that looks like a secret key.")
        null -> {}
    }
}
