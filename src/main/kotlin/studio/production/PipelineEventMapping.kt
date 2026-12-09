package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.events.Stage
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.studioJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The wire name of a stage ("localize", "legalCheck", ...), as the job events carry it. */
fun Stage.wireName(): String = studioJson
    .encodeToJsonElement(Stage.serializer(), this)
    .toString()
    .trim('"')

private fun Stage.sentence(): String = when (this) {
    Stage.LOCALIZE -> "Localizing the copy."
    Stage.LEGAL_CHECK -> "Checking the copy for prohibited words."
    Stage.RESOLVE_HEROES -> "Finding or generating the hero pictures."
    Stage.COMPOSE_AND_CHECK -> "Laying out, drawing and checking every creative."
    Stage.REPORT -> "Writing the run report."
}

private fun Stage.done(): String = when (this) {
    Stage.LOCALIZE -> "The copy is localized"
    Stage.LEGAL_CHECK -> "The legal check is done"
    Stage.RESOLVE_HEROES -> "The hero pictures are ready"
    Stage.COMPOSE_AND_CHECK -> "The creatives are drawn and checked"
    Stage.REPORT -> "The run report is written"
}

/**
 * How a picture that was already in the library came to be there, in words for the sentence "The hero image of X is
 * ...".
 */
private fun AssetOrigin?.heroWording(): String = when (this) {
    AssetOrigin.UPLOADED -> "uploaded by you"
    AssetOrigin.SEEDED -> "one of the studio's starting pictures"
    AssetOrigin.GENERATED -> "a picture generated earlier and chosen for this product"
    AssetOrigin.EDITED -> "an edited picture from the library"
    AssetOrigin.DERIVED -> "a picture made from another one in the library"
    AssetOrigin.EXPORTED -> "an exported picture from the library"
    null -> "taken from the library"
}

private fun HeroSource.sentence(origin: AssetOrigin?): String = when (this) {
    HeroSource.SUPPLIED -> origin.heroWording()
    HeroSource.GENERATED_EARLIER -> "reused from an earlier generation"
    HeroSource.GENERATED_NOW -> "generated now"
    HeroSource.PLACEHOLDER -> "drawn as a placeholder"
}

/**
 * One pipeline event as a job event (G.2): its type, its stage, one plain sentence, and the event's own fields as data.
 */
class ForwardedEvent(
    val type: String,
    val stage: String?,
    val message: String,
    val data: JsonObject
)

/**
 * The job event for [e] in campaign [campaign]. Names are the campaign's own (product names, format names) so that a
 * sentence reads on its own; [formatName] gives a format's name. The data is the PipelineEvent as the pipeline wrote
 * it, without its "type" tag; the document a creativeDone carries stays in memory and is never part of it.
 */
fun forwardPipelineEvent(
    e: PipelineEvent,
    campaign: Campaign,
    /** The recorded origin of the picture chosen as a product's hero, or null when none is chosen. */
    heroOrigin: (productId: String) -> AssetOrigin? = { null },
    formatName: (String) -> String?
): ForwardedEvent {
    fun product(id: String) = campaign.brief.products.firstOrNull { it.id == id }?.name ?: id

    fun creative(productId: String, formatId: String, locale: String): String {
        val productName = product(productId)
        val format = formatName(formatId) ?: formatId

        return "$productName, $format ($locale)"
    }

    val tree = studioJson.encodeToJsonElement(PipelineEvent.serializer(), e) as JsonObject
    val data = JsonObject(tree.filterKeys { it != "type" })
    val type = (tree["type"] as JsonPrimitive).content

    return when (e) {
        is PipelineEvent.StageStarted -> ForwardedEvent(
            type = type,
            stage = e.stage.wireName(),
            message = e.stage.sentence(),
            data = data
        )

        is PipelineEvent.StageFinished -> ForwardedEvent(
            type = type,
            stage = e.stage.wireName(),
            message = "${e.stage.done()} (${e.ms} ms).",
            data = data
        )

        is PipelineEvent.HeroStarted -> ForwardedEvent(
            type = type,
            stage = Stage.RESOLVE_HEROES.wireName(),
            message = "Looking for the hero picture of ${product(e.productId)} (${e.shape}).",
            data = data
        )

        is PipelineEvent.HeroResolved -> {
            val productName = product(e.productId)
            val source = e.source.sentence(heroOrigin(e.productId))

            ForwardedEvent(
                type = type,
                stage = Stage.RESOLVE_HEROES.wireName(),
                message = "The hero picture of $productName (${e.shape}) is $source (${e.ms} ms).",
                data = data
            )
        }

        is PipelineEvent.HeroFailed -> ForwardedEvent(
            type = type,
            stage = Stage.RESOLVE_HEROES.wireName(),
            message = "No hero picture for ${product(e.productId)} (${e.shape}): ${e.message}",
            data = data
        )

        is PipelineEvent.CreativeDone -> ForwardedEvent(
            type = type,
            stage = Stage.COMPOSE_AND_CHECK.wireName(),
            message = "${creative(e.productId, e.formatId, e.locale)} is done.",
            data = buildJsonObject {
                put("key", "${e.productId}/${e.formatId}/${e.locale}")
                data.forEach { (key, value) -> put(key, value) }
            }
        )

        is PipelineEvent.CreativeFailed -> ForwardedEvent(
            type = type,
            stage = Stage.COMPOSE_AND_CHECK.wireName(),
            message = "${creative(e.productId, e.formatId, e.locale)} could not be created: ${e.reason}",
            data = buildJsonObject {
                put("key", "${e.productId}/${e.formatId}/${e.locale}")
                data.forEach { (key, value) -> put(key, value) }
            }
        )

        is PipelineEvent.RunWarning -> {
            val said = studioWarning(e.message, campaign)

            ForwardedEvent(
                type = type,
                stage = null,
                message = said,
                data = buildJsonObject {
                    data.forEach { (key, value) -> if (key != "message") put(key, value) }
                    put("message", said)
                }
            )
        }

        is PipelineEvent.LegalFlagged -> {
            val flag = e.flag

            ForwardedEvent(
                type = type,
                stage = Stage.LEGAL_CHECK.wireName(),
                message = "The ${flag.locale} copy contains the prohibited word \"${flag.word}\": ${flag.message}",
                data = data
            )
        }
    }
}

private val placeholderWarning = Regex(
    "(\\d+) placeholder image\\(s\\) used: the placeholder generator ran \\(chosen with --generator, or because no " +
        "image API key is set\\)"
)
private val referenceWarning = Regex(
    "product (.+): the reference photo was not used, as the (.+) generator cannot take one"
)
private val adCopyWarning = Regex("no call to action or legal line for (\\S+): add adCopy\\[\"(.+)\"] to brand\\.json")

/**
 * A warning of the pipeline's run as the studio says it. The pipeline words its warnings for its own log (it names a
 * flag and a file); it gives them no kind, so each known one is recognized by its wording (pinned by
 * PipelineWarningWordingTest, which fails when the pipeline rewords one) and said again in terms of the studio's pages.
 * Any other warning is passed on as it is.
 */
fun studioWarning(text: String, campaign: Campaign): String {
    placeholderWarning.matchEntire(text)?.let { match ->
        val count = match.groupValues[1].toInt()
        val used = if (count == 1) "1 placeholder picture was used" else "$count placeholder pictures were used"

        return used +
            ": the placeholder was chosen for this run, or no provider key is set. A creative that uses one is " +
                "marked To fix in review until a real picture replaces it."
    }

    referenceWarning.matchEntire(text)?.let { match ->
        val id = match.groupValues[1]
        val name = campaign.brief.products.firstOrNull { it.id == id }?.name ?: id

        return "The reference photo of $name was not used, " +
            "because the ${match.groupValues[2]} generator cannot take one."
    }

    adCopyWarning.matchEntire(text)?.let { match ->
        return "There is no call to action or legal line for ${match.groupValues[1]}: " +
            "add them for that language in the brand kit's ad copy."
    }

    return text
}
