package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.gemini.probeGeminiKey
import io.github.clacy44.creative.pipeline.generate.openai.probeOpenAiKey
import io.github.clacy44.creative.pipeline.generate.photoroom.probePhotoroomKey
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.keys.model.KeyCheckOutcome
import io.github.clacy44.creative.studio.keys.model.KeyCheckView
import io.github.clacy44.creative.studio.serverLog
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** 409 provider_unavailable: the studio was built without a probe. */
const val NO_PROBE_SENTENCE = "This studio was not set up to check keys."

/**
 * What a check came to: its [outcome], the [sentence] for the person, and the HTTP status for the server log (null when
 * there was none).
 */
private class Verdict(
    val outcome: KeyCheckOutcome,
    val sentence: String,
    val status: Int? = null
)

/** The real probe: one model listing request to the provider of [key], or for Photoroom one read of the account. */
suspend fun probeProviderKey(key: ProviderKey, value: String): KeyReply = when (key) {
    ProviderKey.GEMINI -> probeGeminiKey(value)
    ProviderKey.OPENAI -> probeOpenAiKey(value)
    ProviderKey.PHOTOROOM -> probePhotoroomKey(value)
}

/**
 * Asks the provider of [key] whether it accepts the key the store holds, once and within [KEY_CHECK_TIMEOUT], and says
 * what came of it. Only the saved key is asked about, and the answer names the version of it that was asked. Every
 * sentence is the studio's own: the provider's free text is never quoted, only a code word of letters, and each
 * sentence passes the removal of every key in [held].
 */
suspend fun checkKey(store: KeyStore, key: ProviderKey, held: Collection<String>): KeyCheckView {
    val probe = store.probe ?: throw conflict("provider_unavailable", NO_PROBE_SENTENCE)
    val snapshot = store.snapshotOf(key)
    val value = snapshot.value

    if (value.isNullOrBlank())
        throw conflict("no_key", "There is no ${key.label} key to check. Save one first.")

    if (!usableKey(value))
        throw conflict("key_unusable", "The ${key.label} key has a character a key cannot have, so it cannot be sent to check it. Replace it.")

    val verdict = verdictOf(probe, key, value, store.fromEnvironment(key.setting))
    serverLog.info(
        "Checked the {} key: {}{}.",
        key.label,
        verdict.outcome.name.lowercase(),
        verdict.status?.let { " (HTTP $it)" }.orEmpty()
    )

    return KeyCheckView(
        provider = key.id,
        version = snapshot.version,
        outcome = verdict.outcome,
        sentence = redactSecrets(verdict.sentence, held)
    )
}

/**
 * What asking [probe] came to: a reply is judged, and a timeout, a reply that is too large and no reply are each their
 * own sentence.
 */
private suspend fun verdictOf(probe: KeyProbe, key: ProviderKey, value: String, outside: Boolean): Verdict = try {
    val reply = withTimeoutOrNull(KEY_CHECK_TIMEOUT) { probe(key, value) }

    when {
        reply == null -> timedOut(key, outside)
        reply.noReply -> unreached(key, outside)
        else -> judged(key, reply, outside)
    }
} catch (e: CancellationException) {
    throw e
} catch (_: SocketTimeoutException) {
    timedOut(key, outside)
} catch (_: ImageGenerationException) {
    unreadable(key, outside)
} catch (e: Exception) {
    serverLog.warn("Checking the {} key failed with {}.", key.label, e.javaClass.simpleName)
    unreached(key, outside)
}

/** What a sentence says of where the key is kept: set outside Proofset (by an environment variable) when [outside], else saved. */
private fun kept(outside: Boolean) = if (outside) "It is set outside Proofset." else "It is saved."

/** The verdict for a provider that did not answer within the time allowed: the key was not checked, and where it is kept is said. */
private fun timedOut(key: ProviderKey, outside: Boolean) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} did not answer in ${KEY_CHECK_TIMEOUT.inWholeSeconds} s, so the key was not checked. ${kept(outside)}"
    )

/** The verdict for a provider that could not be reached at all: the key was not checked, and where it is kept is said. */
private fun unreached(key: ProviderKey, outside: Boolean) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} could not be reached, so the key was not checked. ${kept(outside)} Check the internet connection."
    )

/** The verdict for an answer in a form the studio does not read: the key was not checked, and where it is kept is said. */
private fun unreadable(key: ProviderKey, outside: Boolean, status: Int? = null) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} answered in a form Proofset does not read, so the key was not checked. ${kept(outside)}",
        status
    )

/** The verdict on a [reply] that has a status: accepted, refused, limited, or one that tells nothing. */
private fun judged(key: ProviderKey, reply: KeyReply, outside: Boolean): Verdict {
    if (reply.status == 200)
        return if (reply.listed) accepted(key, reply) else unreadable(key = key, outside = outside, status = 200)

    val code = reply.codeWord

    return when {
        refuses(key, reply) -> Verdict(
            KeyCheckOutcome.REFUSED,
            "${key.label} refused this key${code?.let { " ($it)" }.orEmpty()}. ${refusedKeptSentence(outside)}${emptyAccountHint(key)}",
            reply.status
        )
        reply.rateLimited -> Verdict(
            outcome = KeyCheckOutcome.UNANSWERED,
            sentence = "${key.label} is limiting this account right now (HTTP 429${code?.let { ", $it" }.orEmpty()}), so the key was not checked. ${kept(outside)}",
            status = 429
        )
        else -> Verdict(
            KeyCheckOutcome.UNANSWERED,
            "${key.label} answered HTTP ${reply.status}${code?.let { " ($it)" }.orEmpty()}, so this check could not tell whether the key works. ${kept(outside)}",
            reply.status
        )
    }
}

/** What a refusal says of the key it refused: a saved key can be replaced or removed here, one set outside Proofset only where it is set. */
private fun refusedKeptSentence(outside: Boolean) =
    if (outside) "It is set outside Proofset: change the variable and restart Proofset." else "It is saved: replace it or remove it."

/**
 * The verdict for a provider that accepted the key: Gemini and OpenAI listed their models for it, and Photoroom read out
 * its account ([reply] says how many images are left). Nothing was made and no image was used.
 */
private fun accepted(key: ProviderKey, reply: KeyReply) =
    Verdict(
        outcome = KeyCheckOutcome.ACCEPTED,
        sentence = when (key) {
            ProviderKey.GEMINI, ProviderKey.OPENAI ->
                "${key.label} accepted this key. The check asked ${key.label} which models the key can use; nothing was made."
            ProviderKey.PHOTOROOM -> "${key.label} accepted this key. ${imagesLeftSentence(reply.imagesLeft)} the check read the account and used none."
        },
        status = 200
    )

/** What the account read says of the images left, as the start of a sentence that goes on after a semicolon. */
private fun imagesLeftSentence(imagesLeft: Int?): String = when (imagesLeft) {
    null -> "It did not say how many images are left;"
    1 -> "The account has 1 image left;"
    else -> "The account has $imagesLeft images left;"
}

/** What a refusal adds for a provider that refuses a key in the same words when its account has nothing left. */
private fun emptyAccountHint(key: ProviderKey): String =
    if (key == ProviderKey.PHOTOROOM) " Photoroom also answers this way when the account has no images left." else ""

/**
 * True when the reply is the provider saying it does not accept the key: Gemini's 401 and 403 and its 400
 * INVALID_ARGUMENT (what it answers for a key that is not valid), OpenAI's 401, Photoroom's 401 and 403.
 */
internal fun refuses(key: ProviderKey, reply: KeyReply): Boolean = when (key) {
    ProviderKey.GEMINI -> reply.status == 401 || reply.status == 403 || (reply.status == 400 && reply.codeWord == "INVALID_ARGUMENT")
    ProviderKey.OPENAI -> reply.status == 401
    ProviderKey.PHOTOROOM -> reply.status == 401 || reply.status == 403
}
