package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.ModelListing
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** How long a provider's list of models is kept before the provider is asked again. */
val MODEL_LIST_TTL: Duration = 5.minutes

/** The status of a reply that listed the models. */
private const val LISTED_STATUS = 200

/** True when the provider answered that it does not accept the key: a 401 or a 403, or what [refuses] reads as a refusal. */
private fun KeyReply.refusesKey(key: ProviderKey): Boolean = status == 401 || status == 403 || refuses(key, this)

/**
 * The model lists of the providers the studio has asked, kept for [MODEL_LIST_TTL]. Per provider it keeps the unfiltered
 * models of the last listing that was a 200, the version of the key it was asked with and the time ([now], in
 * milliseconds); a failed listing is never kept, and a listing that the provider answers with a refusal of the key takes
 * away the list kept for that key. A saved or removed key changes the version, so a list is never shown
 * for another key than the one it was asked with. One list serves every model setting of a provider. Two requests at
 * once may both ask the provider; nothing depends on their order. Only model names are kept.
 */
class ModelLists(
    private val lister: ModelLister,
    private val now: () -> Long = System::currentTimeMillis
) {

    private class Kept(
        val version: Int,
        val at: Long,
        val models: List<ListedModel>
    )

    private val kept = ConcurrentHashMap<ProviderKey, Kept>()

    /**
     * The models of [key]'s provider: the list kept for this [version] of the key when it is younger than
     * [MODEL_LIST_TTL] and [refresh] is false, else a listing asked of the provider with the key [value]. A failure
     * the lister throws is thrown.
     */
    suspend fun listing(key: ProviderKey, value: String, version: Int, refresh: Boolean): ProviderListing {
        val earlier = kept[key]

        if (!refresh && earlier != null && earlier.version == version && now() - earlier.at < MODEL_LIST_TTL.inWholeMilliseconds)
            return ProviderListing(ModelListing(KeyReply(LISTED_STATUS, listed = true), earlier.models), asked = false)

        val answer = lister(key, value)

        if (answer.reply.status == LISTED_STATUS)
            kept[key] = Kept(version, now(), answer.models)
        else if (answer.reply.refusesKey(key))
            kept.remove(key)

        return ProviderListing(answer, asked = true)
    }
}
