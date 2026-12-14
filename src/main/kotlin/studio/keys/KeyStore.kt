package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ModelListing
import io.github.clacy44.creative.pipeline.utils.settingsFrom
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.keys.model.ProviderKeyView
import io.github.clacy44.creative.studio.serverLog
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Asks a provider, with the key `value` of `key`, whether it accepts the key: one real request that makes nothing.
 * Tests pass a scripted one.
 */
typealias KeyProbe = suspend (key: ProviderKey, value: String) -> KeyReply

/**
 * Asks a provider, with the key `value` of `key`, for the models it lists: one real request that makes nothing. Tests
 * pass a scripted one.
 */
typealias ModelLister = suspend (key: ProviderKey, value: String) -> ModelListing

/** 500 settings_not_saved: the settings file could not be written when model settings were saved. */
private const val MODELS_NOT_SAVED_SENTENCE = "The model settings could not be saved: Proofset's settings file could not be written. Nothing was changed."

/**
 * What the studio knows of one provider's key at one moment: the [value] (null when none is set) and the [version] of
 * it.
 */
class KeySnapshot(
    val value: String?,
    val version: Int
)

/**
 * The settings of one moment and the number of changes made to each provider's key since the start; replaced whole,
 * never changed.
 */
private class KeyState(
    val settings: Map<String, String>,
    val versions: Map<String, Int>
)

/**
 * The provider keys of a running studio. [start] is what the start read (the settings file under the environment);
 * [current] is the settings with the keys saved or removed since, an immutable map that is swapped whole, so that
 * whoever reads it sees one moment. [held] is every key value the studio has held since it started and only grows, so
 * that a message that quotes a key that was replaced or removed is still cleaned. Writes are one at a time, and a key
 * that [environment] sets is read-only here (it would hide a saved one at the next start). [file] is null for a studio
 * that cannot save; [probe] is null for one that cannot check a key and [lister] for one that cannot list models.
 */
class KeyStore(
    val file: KeyFile?,
    private val environment: Map<String, String>,
    val probe: KeyProbe?,
    val lister: ModelLister? = null
) {

    /** What the start read: the settings file, then the environment over it. */
    val start: Map<String, String> = file?.let { settingsFrom(it.path, environment) } ?: environment.filterValues { it.isNotBlank() }

    private val state = AtomicReference(KeyState(settings = start, versions = emptyMap()))
    private val heldValues = CopyOnWriteArraySet(
        ProviderKey.entries.mapNotNull { start[it.setting] }.filter { it.isNotBlank() }
    )
    private val writes = Mutex()

    init {
        file?.removeStaleTemps()
    }

    /** The settings now: the start's, with the keys saved or removed since. */
    fun current(): Map<String, String> = state.get().settings

    /** Every key value held since the start, replaced and removed ones included. */
    fun held(): List<String> = heldValues.toList()

    /**
     * Holds [value] as [held] does the keys: it is cleaned from every message from here on, and stays held until the
     * studio is started again, also when the setting it came from is replaced or removed. For a secret that is not a
     * provider key (the delivery webhook's key and the secret part of its address); a blank value is not held.
     */
    fun hold(value: String) {
        if (value.isNotBlank())
            heldValues.add(value)
    }

    /** The key of [key] now and the version it has, read together. */
    fun snapshotOf(key: ProviderKey): KeySnapshot {
        val now = state.get()

        return KeySnapshot(now.settings[key.setting], now.versions[key.id] ?: 0)
    }

    /** The number of changes made to the key of [key] since the start. */
    fun version(key: ProviderKey): Int = snapshotOf(key).version

    /**
     * Where the key of [key] comes from: the environment when it sets one (it wins over the file), else the settings
     * file when a key is held, else nowhere.
     */
    fun source(key: ProviderKey): KeySource = when {
        fromEnvironment(key.setting) -> KeySource.ENVIRONMENT
        current()[key.setting]?.isNotBlank() == true -> KeySource.FILE
        else -> KeySource.NONE
    }

    /**
     * True when the environment sets [name] to a value that is not blank: it wins over the settings file, so the studio
     * cannot change it.
     */
    fun fromEnvironment(name: String): Boolean = environment[name]?.isNotBlank() == true

    /**
     * What the settings say of [key]: never the key itself. [lockedReason] says why the studio cannot change keys, when
     * it cannot.
     */
    fun view(key: ProviderKey, lockedReason: String? = null): ProviderKeyView {
        val snapshot = snapshotOf(key)
        val source = source(key)

        return ProviderKeyView(
            provider = key.id,
            name = key.label,
            setting = key.setting,
            configured = !snapshot.value.isNullOrBlank(),
            usable = usableKey(snapshot.value),
            source = source,
            editable = file != null && source != KeySource.ENVIRONMENT && lockedReason == null,
            lockedReason = lockedReason,
            fileAlsoHolds = fileAlsoHolds(key),
            version = snapshot.version
        )
    }

    /**
     * Saves [value] as the key of [key]: the value is checked first and then held (so that it is cleaned from every
     * message from here on), written to the settings file, and made the current key. A refusal is a fixed sentence that
     * holds no part of the value; a failed write leaves the file and the current key as they were, and a caller that is
     * cancelled once the write began still sees the file, the current key and the version agree, because the write and
     * the publication run to their end.
     */
    suspend fun save(key: ProviderKey, value: String): ProviderKeyView {
        keyProblem(value)?.let { throw badRequest(it) }
        val target = writableFile(key)

        return writes.withLock {
            heldValues.add(value)
            withContext(NonCancellable) {
                write(
                    target = target,
                    key = key,
                    value = value,
                    done = "saved"
                )
                publish(key, value)
                serverLog.info("The {} key was saved in the settings file.", key.label)
            }

            view(key)
        }
    }

    /** Removes the key of [key] from the settings file and from the current settings; the value stays in [held]. */
    suspend fun remove(key: ProviderKey): ProviderKeyView {
        val target = writableFile(key)

        return writes.withLock {
            withContext(NonCancellable) {
                val changed = write(
                    target = target,
                    key = key,
                    value = null,
                    done = "removed"
                )

                if (changed || current()[key.setting] != null) {
                    publish(key = key, value = null)
                    serverLog.info("The {} key was removed from the settings file.", key.label)
                }
            }

            view(key)
        }
    }

    /**
     * Writes [changes] to the settings file as one change (a null value removes every line that sets the name) and makes
     * them part of [current], so that the next call reads them. A provider key is never changed here (that is [save] and
     * [remove]). 409 keys_fixed without a file, 409 setting_from_environment for a name the environment sets, and the
     * refusals of a file that cannot be changed as [save] words them. One write at a time, with the keys' own lock; the
     * write and the publication run to their end once begun, and the key versions do not move. The log line holds the
     * names, never a value.
     */
    suspend fun saveSettings(changes: Map<String, String?>) {
        val keySettings = ProviderKey.entries.map { it.setting }

        require(changes.keys.none { it in keySettings }) { "a provider key is changed with save and remove" }

        val target = file ?: throw conflict("keys_fixed", KEYS_FIXED_SENTENCE)

        changes.keys.firstOrNull(::fromEnvironment)?.let { name ->
            throw conflict("setting_from_environment", environmentSentence(name), buildJsonObject { put("setting", name) })
        }

        writes.withLock {
            withContext(NonCancellable) {
                changeFile(MODELS_NOT_SAVED_SENTENCE) { target.writeAll(changes) }

                publish(changes)
                serverLog.info("Model settings were saved in the settings file: {}.", changes.keys.joinToString(", "))
            }
        }
    }

    /**
     * The settings file when the key of [key] can be changed through it; 409 keys_fixed without a file, and 409
     * key_from_environment when the environment sets the key.
     */
    private fun writableFile(key: ProviderKey): KeyFile {
        val target = file ?: throw conflict("keys_fixed", KEYS_FIXED_SENTENCE)

        if (source(key) == KeySource.ENVIRONMENT)
            throw conflict(
                "key_from_environment",
                "${key.label}'s key comes from the environment variable ${key.setting}, which Proofset reads before its settings file, so a key saved here would not be used. Change or clear the variable and restart Proofset."
            )

        return target
    }

    /**
     * Changes the file, on the file system's threads; a file that cannot be changed is 409 settings_file_unreadable or
     * 500 settings_not_saved, with a fixed sentence.
     */
    private suspend fun write(target: KeyFile, key: ProviderKey, value: String?, done: String): Boolean =
        changeFile("The key could not be $done: Proofset's settings file could not be written. Nothing was changed.") {
            target.write(key.setting, value)
        }

    /**
     * Runs [change] on the file system's threads; a file that cannot be changed is 409 settings_file_unreadable, or 500
     * settings_not_saved saying [notSaved].
     */
    private suspend fun changeFile(notSaved: String, change: () -> Boolean): Boolean = try {
        withContext(Dispatchers.IO) { change() }
    } catch (e: KeyFileException) {
        serverLog.warn("The settings file could not be changed ({}).", e.reason)

        if (e.notText)
            throw conflict("settings_file_unreadable", "Proofset's settings file is not plain text it can change safely, so nothing was written. Fix or remove the file, then try again.")

        throw ApiException(HttpStatusCode.InternalServerError, "settings_not_saved", notSaved)
    }

    /** Makes [value] (or none) the current key of [key] and counts the change. */
    private fun publish(key: ProviderKey, value: String?) {
        state.updateAndGet { old ->
            val settings = if (value == null) old.settings - key.setting else old.settings + (key.setting to value)
            val versions = old.versions + (key.id to (old.versions[key.id] ?: 0) + 1)

            KeyState(settings, versions)
        }
    }

    /** Makes [changes] part of the current settings: a null removes the name, a value replaces it. The key versions stay. */
    private fun publish(changes: Map<String, String?>) {
        state.updateAndGet { old ->
            val settings = changes.entries.fold(old.settings) { map, (name, value) ->
                if (value == null) map - name else map + (name to value)
            }

            KeyState(settings, old.versions)
        }
    }

    /**
     * True when the environment decides the key of [key] and the settings file holds one too, which is not used while
     * the variable is set.
     */
    private fun fileAlsoHolds(key: ProviderKey): Boolean {
        if (source(key) != KeySource.ENVIRONMENT)
            return false

        val saved = runCatching { file?.read()?.get(key.setting) }.getOrNull()

        return saved?.isNotBlank() == true
    }
}
