package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.impl.HttpReply
import io.github.clacy44.creative.pipeline.generate.impl.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.impl.probeGeminiKey
import io.github.clacy44.creative.pipeline.generate.impl.probeOpenAiKey
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.model.KeyCheckOutcome
import io.github.clacy44.creative.studio.model.KeyCheckView
import io.github.clacy44.creative.studio.run.redactSecrets
import io.github.clacy44.creative.studio.run.usableKey
import io.github.clacy44.creative.studio.serverLog
import java.net.http.HttpTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 409 provider_unavailable: the studio was built without a probe. */
const val NO_PROBE_SENTENCE = "This studio was not set up to check keys."

/** The words of a provider's machine code (a refusal's reason) that are shown: letters and underscores only. */
private val codeWord = Regex("[A-Za-z_]{3,40}")

/**
 * What a check came to: its [outcome], the [sentence] for the person, and the HTTP status for the server log (null when
 * there was none).
 */
private class Verdict(
    val outcome: KeyCheckOutcome,
    val sentence: String,
    val status: Int? = null
)

/** The real probe: one model listing request to the provider of [key]. */
suspend fun probeProviderKey(key: ProviderKey, value: String): HttpReply = when (key) {
    ProviderKey.GEMINI -> probeGeminiKey(value)
    ProviderKey.OPENAI -> probeOpenAiKey(value)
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
    if (value.isNullOrBlank()) throw conflict("no_key", "There is no ${key.label} key to check. Save one first.")
    if (!usableKey(value)) throw conflict(
        "key_unusable",
        "The ${key.label} key has a character a key cannot have, so it cannot be sent to check it. Replace it."
    )
    val verdict = verdictOf(probe, key, value)
    serverLog.info(
        "Checked the {} key: {}{}.",
        key.label,
        verdict.outcome.name.lowercase(),
        verdict.status?.let { " (HTTP $it)" }.orEmpty()
    )
    return KeyCheckView(key.id, snapshot.version, verdict.outcome, redactSecrets(verdict.sentence, held))
}

/**
 * What asking [probe] came to: a reply is judged, and a timeout, a reply that is too large and no reply are each their
 * own sentence.
 */
private suspend fun verdictOf(probe: KeyProbe, key: ProviderKey, value: String): Verdict = try {
    val reply = withTimeoutOrNull(KEY_CHECK_TIMEOUT) { probe(key, value) }
    when {
        reply == null -> timedOut(key)
        reply.noReply -> unreached(key)
        else -> judged(key, reply)
    }
} catch (e: CancellationException) {
    throw e
} catch (e: HttpTimeoutException) {
    timedOut(key)
} catch (e: ImageGenerationException) {
    unreadable(key)
} catch (e: Exception) {
    serverLog.warn("Checking the {} key failed with {}.", key.label, e.javaClass.simpleName)
    unreached(key)
}

/** The verdict for a provider that did not answer within the time allowed: the key was not checked, and it is saved. */
private fun timedOut(key: ProviderKey) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} did not answer in ${KEY_CHECK_TIMEOUT.inWholeSeconds} s, so the key was not checked. It is saved."
    )

/** The verdict for a provider that could not be reached at all: the key was not checked, and it is saved. */
private fun unreached(key: ProviderKey) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} could not be reached, so the key was not checked. It is saved. Check the internet connection."
    )

/** The verdict for an answer in a form the studio does not read: the key was not checked, and it is saved. */
private fun unreadable(key: ProviderKey, status: Int? = null) =
    Verdict(
        KeyCheckOutcome.UNANSWERED,
        "${key.label} answered in a form Proofset does not read, so the key was not checked. It is saved.",
        status
    )

/** The verdict on a [reply] that has a status: accepted, refused, limited, or one that tells nothing. */
private fun judged(key: ProviderKey, reply: HttpReply): Verdict {
    val code = codeOf(key, reply.body)
    return when {
        reply.status == 200 -> if (listsModels(key, reply.body)) accepted(key) else unreadable(key, 200)
        refuses(key, reply) -> Verdict(
            KeyCheckOutcome.REFUSED,
            "${key.label} refused this key${code?.let { " ($it)" }.orEmpty()}. It is saved: replace it or remove it.",
            reply.status
        )
        reply.rateLimited ->
            Verdict(KeyCheckOutcome.UNANSWERED, "${key.label} is limiting this account right now (HTTP 429${code?.let { ", $it" }.orEmpty()}), so the key was not checked. It is saved.", 429)
        else ->
            Verdict(KeyCheckOutcome.UNANSWERED, "${key.label} answered HTTP ${reply.status}${code?.let { " ($it)" }.orEmpty()}, so this check could not tell whether the key works. It is saved.", reply.status)
    }
}

/** The verdict for a provider that listed its models for the key: the key is accepted, and nothing was made. */
private fun accepted(key: ProviderKey) =
    Verdict(
        KeyCheckOutcome.ACCEPTED,
        "${key.label} accepted this key. The check asked ${key.label} which models the key can use; nothing was made.",
        200
    )

/**
 * True when the reply is the provider saying it does not accept the key: Gemini's 401 and 403 and its 400 for an
 * invalid key, OpenAI's 401.
 */
private fun refuses(key: ProviderKey, reply: HttpReply): Boolean = when (key) {
    ProviderKey.GEMINI -> reply.status == 401 || reply.status == 403 || (reply.status == 400 && "API_KEY_INVALID" in reasonsOf(reply.body))
    ProviderKey.OPENAI -> reply.status == 401
}

/** True when [body] is the JSON object that lists models: a "models" array for Gemini, a "data" array for OpenAI. */
private fun listsModels(key: ProviderKey, body: String): Boolean {
    val field = if (key == ProviderKey.GEMINI) "models" else "data"
    return (parsed(body) as? JsonObject)?.get(field) is JsonArray
}

/** [body] read as JSON, or null when it is not JSON. */
private fun parsed(body: String): JsonElement? = try {
    Json.parseToJsonElement(body)
} catch (e: IllegalArgumentException) {
    null
}

/** The error object of a reply: its own "error" member (an array that wraps the reply is unwrapped), or null. */
private fun errorOf(body: String): JsonObject? {
    val root = parsed(body)
    return ((if (root is JsonArray) root.firstOrNull() else root) as? JsonObject)?.get("error") as? JsonObject
}

/** The characters of this element when it is a JSON string, else null. */
private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Every reason named in error.details of a Gemini error reply. */
private fun reasonsOf(body: String): List<String> =
    (errorOf(body)?.get("details") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.get("reason").text() }

/**
 * The provider's code word for a refusal (Gemini's reason, else its status; OpenAI's code, else its type), or null when
 * there is none of letters and underscores only.
 */
private fun codeOf(key: ProviderKey, body: String): String? {
    val error = errorOf(body) ?: return null
    val candidates = when (key) {
        ProviderKey.GEMINI -> reasonsOf(body) + listOfNotNull(error["status"].text())
        ProviderKey.OPENAI -> listOfNotNull(error["code"].text(), error["type"].text())
    }
    return candidates.firstOrNull { codeWord.matches(it) }
}
