package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.delivery.model.DeliverySettingsView
import io.github.clacy44.creative.studio.keys.KEYS_FIXED_SENTENCE
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyFileException
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.MAX_KEY_LENGTH
import io.github.clacy44.creative.studio.serverLog
import io.ktor.http.HttpStatusCode
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The setting that holds the webhook's address; the studio reads it from the settings file only, never the environment. */
const val WEBHOOK_URL_SETTING = "DELIVERY_WEBHOOK_URL"

/** The setting that holds the webhook's key, in the settings file beside [WEBHOOK_URL_SETTING]. */
const val WEBHOOK_KEY_SETTING = "DELIVERY_WEBHOOK_KEY"

/** The most characters an address saved here has. */
private const val MAX_ADDRESS_LENGTH = 2048

/** The fewest characters the path of an address has after its leading slash, so that its secret part is removed in pieces. */
private const val MIN_TOKEN_LENGTH = 16

/** The fewest characters a key saved here has: the length of the shortest piece the redaction removes. */
private const val MIN_WEBHOOK_KEY_LENGTH = 8

/** The only host that may be called without TLS: this computer, and only by this exact spelling. */
private const val LOOPBACK_HOST = "127.0.0.1"

private const val NOT_AN_ADDRESS = "That is not a web address Proofset can use. Paste the whole address, which starts with https."

private const val NOT_PLAIN_ADDRESS = "The address must be written plainly, as the webhook's own page shows it."

/** A key that begins like a host and a path (hook.example.test/...), which is a scheme-less address pasted in the wrong field. */
private val hostAndPath = Regex("^[A-Za-z0-9.-]*\\.[A-Za-z]{2,}/")

/** True when [char] is one a pasted address or key never has: a space, a control or non-ASCII character, or a quote. */
private fun isUnusable(char: Char): Boolean = char.code !in 0x21..0x7E || char == '"' || char == '\''

/** The path of [address] without its leading slash: the secret part of a Make address, held so that messages lose it. */
private fun tokenOf(address: HttpUrl): String = address.encodedPath.removePrefix("/")

/** Why [address] cannot be saved, in a sentence that never quotes it; null when it can. */
private fun addressProblem(address: String): String? {
    if (address.isBlank())
        return "Paste the webhook address first."

    if (address.any(::isUnusable))
        return "A webhook address has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again."

    if (address.length > MAX_ADDRESS_LENGTH)
        return "A webhook address is at most $MAX_ADDRESS_LENGTH characters long, but this one has ${address.length}."

    val url = address.toHttpUrlOrNull() ?: return NOT_AN_ADDRESS
    val authority = address.substringAfter("://").substringBefore('/')

    return when {
        url.scheme != "https" && !(url.scheme == "http" && url.host == LOOPBACK_HOST) ->
            "The address must start with https. Plain http is allowed only for 127.0.0.1, this computer."
        url.username.isNotEmpty() || url.password.isNotEmpty() || '@' in authority ->
            "The address must not hold a user name or a password."
        url.query != null || url.fragment != null -> "The address must not hold a query or a fragment."
        "://" in address.substringAfter("://") -> "The address's path must not hold another address."
        tokenOf(url).length < MIN_TOKEN_LENGTH ->
            "The address needs a longer path: at least $MIN_TOKEN_LENGTH characters after the host name."
        '%' in address || url.toString() != address -> NOT_PLAIN_ADDRESS
        else -> null
    }
}

/** Why [key] cannot be saved, in a sentence that never quotes it; null when it can. */
private fun webhookKeyProblem(key: String): String? = when {
    key.isBlank() -> "Paste the webhook key first."
    key.any(::isUnusable) ->
        "A webhook key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again."
    hostAndPath.containsMatchIn(key) -> "The key looks like an address. Paste the key itself."
    key.length !in MIN_WEBHOOK_KEY_LENGTH..MAX_KEY_LENGTH ->
        "A webhook key is $MIN_WEBHOOK_KEY_LENGTH to $MAX_KEY_LENGTH characters long, but this one has ${key.length}."
    "://" in key -> "That looks like an address, not a key. Put the address in the address field and the key in the key field."
    else -> null
}

/**
 * Why [address] and [key] cannot be saved as the delivery webhook, in a fixed sentence that never quotes either; null
 * when they can. The address is checked first. The address: 1 to 2,048 characters of printable ASCII with no quote, a URL
 * with scheme https (or http to exactly 127.0.0.1, never localhost), no user name, password, query or fragment, and at
 * least 16 characters of path after the host, written plainly: no percent sign, and exactly as the parsed address reads
 * back (no dot segment, no upper-case host, no default port), so that the secret path that is held is the path that is
 * stored and sent. The key: 8 to 512 characters of printable ASCII with no quote, and no "://",
 * which a pasted address has and which would be held whole.
 */
fun webhookProblem(address: String, key: String): String? = addressProblem(address) ?: webhookKeyProblem(key)

/** The webhook that [address] and [key] make, or null when [webhookProblem] refuses them. */
private fun webhookOf(address: String, key: String): Webhook? {
    if (webhookProblem(address, key) != null)
        return null

    return address.toHttpUrlOrNull()?.let { Webhook(it, key) }
}

/** What the settings file sets, or null when it cannot be read; why is logged as a class name, never a message. */
private fun settingsIn(file: KeyFile): Map<String, String>? = try {
    file.read()
} catch (e: Exception) {
    serverLog.warn("The delivery webhook could not be read from the settings file ({}).", e.javaClass.simpleName)
    null
}

/**
 * The webhook the settings file holds, or null when it holds none, only one of its two settings, a value that breaks a
 * rule, or cannot be read. Why it is ignored is logged as a fixed sentence, never the value.
 */
private fun loadWebhook(settings: Map<String, String>): Webhook? {
    val address = settings[WEBHOOK_URL_SETTING]
    val key = settings[WEBHOOK_KEY_SETTING]

    if (address == null && key == null)
        return null

    if (address == null || key == null) {
        serverLog.warn("The delivery webhook in the settings file was ignored: only one of its two settings is there.")
        return null
    }

    val problem = webhookProblem(address, key)

    if (problem != null) {
        serverLog.warn("The delivery webhook in the settings file was ignored: {}", problem)
        return null
    }

    return webhookOf(address, key)
}

/**
 * The delivery webhook of a running studio: its address and key, kept in the settings file ([KeyStore.file]) under
 * [WEBHOOK_URL_SETTING] and [WEBHOOK_KEY_SETTING], both written in one move. [save] and [remove] answer with the view built
 * inside their lock. It is read from that file only, once, when
 * the studio starts (the environment is never a source), and then changed only by [save] and [remove], which are one at a
 * time. The webhook is swapped whole, so that whoever reads [current] sees one webhook. The key and the path of the
 * address (the part that is secret) are held in [keyStore] at start and before a save writes, so every message is cleaned
 * of them as of a provider key; the host is not held. A studio without a key store has no file, so it has no webhook and
 * cannot save one.
 */
class WebhookSettings(private val keyStore: KeyStore?) {
    private val now = AtomicReference<Webhook?>(null)
    private val writes = Mutex()

    init {
        val settings = keyStore?.file?.let(::settingsIn).orEmpty()
        holdStored(settings)
        now.set(loadWebhook(settings))
    }

    /** The webhook now, or null when none is set. */
    fun current(): Webhook? = now.get()

    /**
     * What the settings say of the webhook: whether there is one and its host, never the address's path or the key.
     * [lockedReason] says why the studio cannot change settings, when it cannot.
     */
    fun view(lockedReason: String? = null): DeliverySettingsView {
        val webhook = now.get()

        return DeliverySettingsView(
            configured = webhook != null,
            host = webhook?.host,
            editable = keyStore?.file != null && lockedReason == null,
            lockedReason = lockedReason
        )
    }

    /**
     * Saves [address] and [key] as the webhook: they are checked first by [webhookProblem] (a 400 with its sentence),
     * then held (so that they are cleaned from every message from here on), written to the settings file as one change,
     * and made the current webhook. A failed write leaves the file and the current webhook as they were, and a caller
     * that is cancelled once the write began still sees the file and the current webhook agree, because the write and the
     * publication run to their end. A studio with no settings file is 409 keys_fixed.
     */
    suspend fun save(address: String, key: String): DeliverySettingsView {
        webhookProblem(address, key)?.let { throw badRequest(it) }
        val webhook = webhookOf(address, key) ?: throw badRequest(NOT_AN_ADDRESS)
        val target = writableFile()

        return writes.withLock {
            hold(webhook)
            withContext(NonCancellable) {
                write(target, mapOf(WEBHOOK_URL_SETTING to address, WEBHOOK_KEY_SETTING to key), done = "saved")
                now.set(webhook)
                serverLog.info("The delivery webhook was saved in the settings file.")
            }

            view()
        }
    }

    /** Removes the webhook from the settings file and from the current settings; its values stay held until the next start. */
    suspend fun remove(): DeliverySettingsView {
        val target = writableFile()

        return writes.withLock {
            withContext(NonCancellable) {
                val changed = write(target, mapOf(WEBHOOK_URL_SETTING to null, WEBHOOK_KEY_SETTING to null), done = "removed")

                if (changed || now.get() != null) {
                    now.set(null)
                    serverLog.info("The delivery webhook was removed from the settings file.")
                }
            }

            view()
        }
    }

    /**
     * Holds what the settings file has of the webhook at start, whether or not the pair is usable: a key of at least the
     * floor of a key, and the secret path of the address when it parses and has at least the floor of a path, so that a
     * hand-written value that was ignored is still cleaned from every message. A shorter value is a word, not a secret, and
     * holding it would cut that word out of every message.
     */
    private fun holdStored(settings: Map<String, String>) {
        val store = keyStore ?: return
        settings[WEBHOOK_KEY_SETTING]?.takeIf { it.length >= MIN_WEBHOOK_KEY_LENGTH }?.let(store::hold)
        settings[WEBHOOK_URL_SETTING]?.toHttpUrlOrNull()?.let(::tokenOf)?.takeIf { it.length >= MIN_TOKEN_LENGTH }?.let(store::hold)
    }

    /** Holds the key and the secret path of [webhook] in the key store, so that every message is cleaned of them. */
    private fun hold(webhook: Webhook) {
        val store = keyStore ?: return
        store.hold(webhook.key)
        store.hold(tokenOf(webhook.address))
    }

    /** The settings file, or 409 keys_fixed for a studio that was started without one. */
    private fun writableFile(): KeyFile = keyStore?.file ?: throw conflict("keys_fixed", KEYS_FIXED_SENTENCE)

    /**
     * Changes the file, on the file system's threads; a file that cannot be changed is 409 settings_file_unreadable or
     * 500 settings_not_saved, with a fixed sentence.
     */
    private suspend fun write(target: KeyFile, changes: Map<String, String?>, done: String): Boolean = try {
        withContext(Dispatchers.IO) { target.writeAll(changes) }
    } catch (e: KeyFileException) {
        serverLog.warn("The settings file could not be changed ({}).", e.reason)

        if (e.notText)
            throw conflict("settings_file_unreadable", "Proofset's settings file is not plain text it can change safely, so nothing was written. Fix or remove the file, then try again.")

        throw ApiException(
            HttpStatusCode.InternalServerError,
            "settings_not_saved",
            "The delivery webhook could not be $done: Proofset's settings file could not be written. Nothing was changed."
        )
    }
}
