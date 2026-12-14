package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.keys.model.ModelChoicesRequest
import io.github.clacy44.creative.studio.keys.model.ModelChoicesView
import io.github.clacy44.creative.studio.keys.model.ModelListOutcome
import io.github.clacy44.creative.studio.serverLog
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** 400: the setting asked about is not a model name. */
const val ONLY_MODEL_SENTENCE = "Only a model name has a list."

/** 409 provider_unavailable: the studio was built without a lister. */
const val NO_LISTER_SENTENCE = "This studio was not set up to list models."

/** What every sentence of a listing that did not list says comes of it. */
private const val ONLY_KNOWN = "so only the default and the model in use are listed"

/**
 * What asking for a list came to: its [outcome], the [sentence] for the person (null for a list that has models), the
 * [models] the provider listed, the [detail] for the server log and whether the provider was [asked] (false for a list
 * kept).
 */
private class ListVerdict(
    val outcome: ModelListOutcome,
    val sentence: String? = null,
    val models: List<ListedModel> = emptyList(),
    val detail: String = "",
    val asked: Boolean = true
)

/**
 * The models of the provider of the setting [request] names that fit it: the list kept for the saved key when it is
 * recent, else one listing of the provider with the saved key, within [KEY_CHECK_TIMEOUT]. It is made only when a person
 * opens the list or presses Refresh, and nothing is made. Every sentence is the studio's own: the provider's free text
 * is never quoted, and each sentence passes the removal of every key in [secrets]. A refusal is a fixed sentence: 400 for
 * a setting that is not a model name, 409 provider_unavailable without a lister, 409 no_key and 409 key_unusable.
 */
suspend fun modelChoices(
    store: KeyStore?,
    lists: ModelLists?,
    request: ModelChoicesRequest,
    secrets: Collection<String>
): ModelChoicesView {
    val setting = modelSettingOf(request.setting)?.takeIf { it.isModel() }
    val key = setting?.provider

    if (setting == null || key == null)
        throw badRequest(ONLY_MODEL_SENTENCE)

    if (store == null || lists == null)
        throw conflict("provider_unavailable", NO_LISTER_SENTENCE)

    val snapshot = store.snapshotOf(key)
    val value = snapshot.value

    if (value.isNullOrBlank())
        throw conflict("no_key", "There is no ${key.label} key to ask with. Save one in Provider keys.")

    if (!usableKey(value))
        throw conflict("key_unusable", "The ${key.label} key has a character a key cannot have, so it cannot be sent. Replace it.")

    val verdict = verdictOf(lists, key, value, snapshot.version, request.refresh)

    if (verdict.asked)
        serverLog.info("Listed the {} models: {}{}.", key.label, verdict.outcome.name.lowercase(), verdict.detail)

    val models = setting.choicesFrom(verdict.models, secrets)
    val sentence = verdict.sentence ?: noneFit(key).takeIf { models.isEmpty() }

    return ModelChoicesView(
        setting = setting.setting,
        provider = key.id,
        outcome = verdict.outcome,
        models = models,
        sentence = sentence?.let { redactSecrets(it, secrets) }
    )
}

/**
 * What asking [lists] for the models of [key] came to: a reply is judged, and a timeout, a reply that is too large and no
 * reply are each their own sentence.
 */
private suspend fun verdictOf(lists: ModelLists, key: ProviderKey, value: String, version: Int, refresh: Boolean): ListVerdict = try {
    val answer = withTimeoutOrNull(KEY_CHECK_TIMEOUT) { lists.listing(key, value, version, refresh) }

    if (answer == null)
        timedOut(key)
    else
        judged(key, answer.listing.reply, answer.listing.models, answer.asked)
} catch (e: CancellationException) {
    throw e
} catch (_: SocketTimeoutException) {
    timedOut(key)
} catch (_: ImageGenerationException) {
    ListVerdict(ModelListOutcome.UNANSWERED, "${key.label} answered in a form Proofset does not read, $ONLY_KNOWN.")
} catch (e: Exception) {
    serverLog.warn("Listing the {} models failed with {}.", key.label, e.javaClass.simpleName)
    unreached(key)
}

/** The verdict for a provider that did not answer within the time allowed. */
private fun timedOut(key: ProviderKey) =
    ListVerdict(ModelListOutcome.UNANSWERED, "${key.label} did not answer in ${KEY_CHECK_TIMEOUT.inWholeSeconds} s, $ONLY_KNOWN.")

/** The verdict for a provider that could not be reached at all. */
private fun unreached(key: ProviderKey) =
    ListVerdict(ModelListOutcome.UNANSWERED, "${key.label} could not be reached, $ONLY_KNOWN. Check the internet connection.")

/** The sentence for a list in which no model fits the setting. */
private fun noneFit(key: ProviderKey) = "${key.label} lists no model that fits here."

/** The verdict on a [reply] that has a status: a list, a refusal of the key, limited, or an answer that lists nothing. */
private fun judged(key: ProviderKey, reply: KeyReply, models: List<ListedModel>, asked: Boolean): ListVerdict {
    val label = key.label
    val status = " (HTTP ${reply.status})"

    return when {
        reply.status == 200 -> ListVerdict(ModelListOutcome.LISTED, models = models, detail = " (${models.size} listed)", asked = asked)
        reply.noReply -> unreached(key)
        refuses(key, reply) -> ListVerdict(
            outcome = ModelListOutcome.UNANSWERED,
            sentence = "$label refused the saved key, $ONLY_KNOWN. Check the key in Provider keys.",
            detail = status
        )
        reply.rateLimited -> ListVerdict(
            outcome = ModelListOutcome.UNANSWERED,
            sentence = "$label is limiting this account right now (HTTP 429), $ONLY_KNOWN. Try again in a minute.",
            detail = status
        )
        else -> ListVerdict(ModelListOutcome.UNANSWERED, "$label answered HTTP ${reply.status}, $ONLY_KNOWN.", detail = status)
    }
}
