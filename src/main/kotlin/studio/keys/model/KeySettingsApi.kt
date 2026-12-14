package io.github.clacy44.creative.studio.keys.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Where a provider's key comes from: nowhere, the settings file the studio saves into, or an environment variable that
 * the file cannot override.
 */
@Serializable
enum class KeySource {
    @SerialName("none") NONE,
    @SerialName("file") FILE,
    @SerialName("environment") ENVIRONMENT,
}

/**
 * What the settings say about one provider's key. There is no field that holds the key, a part of it, its length, its
 * last characters or a digest of it: the key is write-only. [editable] is false when the key comes from the environment
 * (the page words that from [source] and [setting]) or when [lockedReason] says why the studio cannot change keys.
 * [fileAlsoHolds] is true when the environment decides the key and the settings file holds another one too. [version]
 * counts the changes of this provider's key since the studio started.
 */
@Serializable
data class ProviderKeyView(
    val provider: String,
    val name: String,
    val setting: String,
    val configured: Boolean,
    val usable: Boolean,
    val source: KeySource,
    val editable: Boolean,
    val lockedReason: String? = null,
    val fileAlsoHolds: Boolean,
    val version: Int
)

/** GET /api/settings/keys: one view for each provider whose key can be set, in the order gemini, openai, photoroom. */
@Serializable
data class KeySettingsView(val keys: List<ProviderKeyView>)

/**
 * The body of PUT /api/settings/keys/{provider}. The text form hides the key, so that no log line or message built from
 * the object can hold it.
 */
@Serializable
class SaveKeyRequest(val key: String) {
    override fun toString() = "SaveKeyRequest(key=[hidden])"
}

/** What asking a provider about a saved key came to: it accepted the key, it refused it, or no answer says either. */
@Serializable
enum class KeyCheckOutcome {
    @SerialName("accepted") ACCEPTED,
    @SerialName("refused") REFUSED,
    @SerialName("unanswered") UNANSWERED,
}

/**
 * The answer of POST /api/settings/keys/{provider}/check: [version] is the version of the key that was asked about,
 * [sentence] says what came of it.
 */
@Serializable
data class KeyCheckView(
    val provider: String,
    val version: Int,
    val outcome: KeyCheckOutcome,
    val sentence: String
)
