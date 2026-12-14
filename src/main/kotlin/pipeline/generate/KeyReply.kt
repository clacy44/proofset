package io.github.clacy44.creative.pipeline.generate

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How long a key check waits for the provider: one try and no more. */
val KEY_CHECK_TIMEOUT: Duration = 10.seconds

/** The largest reply of a key check that is read, in bytes. */
const val MAX_KEY_CHECK_REPLY_BYTES = 256L * 1024

/** The words of a provider's machine code (a refusal's reason) that are shown: letters and underscores only. */
private val codeWord = Regex("[A-Za-z_]{3,40}")

/**
 * What a provider said to a key check, with nothing else of its reply: the HTTP [status] (0 when there was no reply),
 * its [codeWord] for a refusal when it gave one in letters and underscores only, whether a 200 [listed] the models, and
 * how many images the account has left when the provider says so ([imagesLeft]).
 */
class KeyReply(
    val status: Int,
    val codeWord: String? = null,
    val listed: Boolean = false,
    val imagesLeft: Int? = null
) {

    val noReply: Boolean get() = status == 0
    val rateLimited: Boolean get() = status == 429
}

/**
 * One model a provider listed: its [name] as the provider writes it (Gemini's "models/" taken off), the generation
 * methods it supports, [actions] (null when the reply has none), and whether it can think, [thinking] (null when the reply
 * does not say).
 */
class ListedModel(
    val name: String,
    val actions: List<String>? = null,
    val thinking: Boolean? = null
)

/** What a model listing came to: the [reply] as a key check reads it, and the [models] of a 200 (empty otherwise). */
class ModelListing(
    val reply: KeyReply,
    val models: List<ListedModel> = emptyList()
)

/** The most models a listing reads; the pages after that are not asked for. */
const val MAX_LISTED_MODELS = 500

/** The first of the [candidates] that is a code word (3 to 40 letters and underscores), or null. */
internal fun codeWordOf(vararg candidates: String?): String? = candidates.firstOrNull { it != null && codeWord.matches(it) }
