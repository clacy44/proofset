package io.github.clacy44.creative.studio.document.store

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.revisionConflict
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The address of one creative inside a campaign: product, format and locale. Its text form "p/f/l" is the key used
 * everywhere.
 */
data class DocKey(
    val productId: String,
    val formatId: String,
    val locale: String
) {

    override fun toString() = "$productId/$formatId/$locale"

    companion object {
        /** The key for "p/f/l", or null when the text is not three parts. */
        fun parse(key: String): DocKey? {
            val parts = key.split("/")
            return if (parts.size == 3 && parts.none { it.isEmpty() }) DocKey(parts[0], parts[1], parts[2]) else null
        }
    }
}

/** The revision of a saved document and the sha256 (hex) of its file's bytes. */
data class DocStamp(
    val revision: Long,
    val sha256: String
)

private val pretty = Json(documentJson) { prettyPrint = true }
private val failuresSerializer = MapSerializer(String.serializer(), LayoutFailure.serializer())

/**
 * campaigns/<id>/documents/<product>/<format>/<locale>.json and failures.json. The revision belongs to the store: every
 * [write] sets it to the current one plus one. Callers hold the campaign lock around read-modify-write sequences.
 */
class DocumentStore(private val workspace: Workspace) {
    fun keys(campaignId: String): List<DocKey> {
        val root = workspace.resolve("campaigns", campaignId, "documents")

        if (!Files.isDirectory(root))
            return emptyList()

        val keys = Files.walk(root, 3).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }
                .map { file -> keyOf(root.relativize(file)) }
                .toList()
        }

        return keys.sortedBy { it.toString() }
    }

    fun exists(campaignId: String, key: DocKey): Boolean = Files.isRegularFile(fileOf(campaignId, key))

    fun read(campaignId: String, key: DocKey): CreativeDocument? =
        existingFile(campaignId, key)?.let { decodeDocument(Files.readString(it)) }

    /**
     * The stored revision and the sha256 of the saved file's bytes, from one read; null when there is no such document.
     */
    fun stamp(campaignId: String, key: DocKey): DocStamp? {
        val bytes = existingFile(campaignId, key)?.let(Files::readAllBytes) ?: return null

        return DocStamp(revisionIn(String(bytes, Charsets.UTF_8)), sha256Hex(bytes))
    }

    /** The document with its [DocStamp], from one read of the file, so the two always describe the same bytes. */
    fun readStamped(campaignId: String, key: DocKey): StampedDocument? {
        val bytes = existingFile(campaignId, key)?.let(Files::readAllBytes) ?: return null
        val document = decodeDocument(String(bytes, Charsets.UTF_8))

        return StampedDocument(document, DocStamp(document.revision, sha256Hex(bytes)))
    }

    /** The stored revision, read without decoding the layers; null when there is no such document. */
    fun revision(campaignId: String, key: DocKey): Long? = existingFile(campaignId, key)?.let { revisionIn(Files.readString(it)) }

    /**
     * Saves [document] with revision = the stored one + 1 (1 for a new document) and returns it. With [baseRevision]
     * set, a stored revision that differs throws 409 revision_conflict.
     */
    fun write(
        campaignId: String,
        key: DocKey,
        document: CreativeDocument,
        baseRevision: Long? = null
    ): CreativeDocument {
        val current = revision(campaignId, key)

        if (baseRevision != null && current != null && current != baseRevision)
            throw revisionConflict(current)

        val saved = document.copy(revision = (current ?: 0L) + 1)
        workspace.writeJsonAtomic(
            path = fileOf(campaignId, key),
            value = saved,
            serializer = CreativeDocument.serializer(),
            json = pretty
        )

        return saved
    }

    /** A document to store with [DocumentStore.writeMany]: [baseRevision] is as for [DocumentStore.write]. */
    class Pending(
        val key: DocKey,
        val document: CreativeDocument,
        val baseRevision: Long? = null
    )

    /**
     * Saves every document of [pending] as [write] saves one, except that the bucket is given all of them a few at a
     * time before any file on disk changes, so that 60 creatives do not wait for each other. A conflict in any of them
     * is thrown before anything is saved; a refusal of the bucket changes nothing on disk.
     */
    fun writeMany(campaignId: String, pending: List<Pending>) {
        val saved = pending.map { item ->
            val current = revision(campaignId, item.key)

            if (item.baseRevision != null && current != null && current != item.baseRevision)
                throw revisionConflict(current)

            val document = item.document.copy(revision = (current ?: 0L) + 1)
            fileOf(campaignId, item.key) to workspace.encodeJson(document, CreativeDocument.serializer(), pretty)
        }

        workspace.writeAll(saved)
    }

    /**
     * The asset references (image and logo layers) of one document, read from the raw JSON so a newer layer type cannot
     * hide one.
     */
    fun assetRefs(campaignId: String, key: DocKey): Set<String> {
        val file = existingFile(campaignId, key) ?: return emptySet()
        val tree = documentJson.parseToJsonElement(Files.readString(file)) as? JsonObject
        val layers = tree?.get("layers") as? JsonArray ?: return emptySet()

        return layers.mapNotNull { ((it as? JsonObject)?.get("asset") as? JsonPrimitive)?.contentOrNull }.toSet()
    }

    /**
     * The fonts one document names: the font of each text, button and badge layer (in a group or not) and the font of a
     * text's accent, read from the raw JSON so that a layer of a kind this version does not know cannot hide one. A
     * document that cannot be read as JSON names none: it cannot be drawn either.
     */
    fun fontRefs(campaignId: String, key: DocKey): Set<FontRef> {
        val file = existingFile(campaignId, key) ?: return emptySet()

        val layers = try {
            (documentJson.parseToJsonElement(Files.readString(file)) as? JsonObject)?.get("layers") as? JsonArray
        } catch (_: IllegalArgumentException) {
            null
        } ?: return emptySet()

        return layers
            .filterIsInstance<JsonObject>()
            .flatMap { layer -> listOfNotNull(layer["font"], (layer["accent"] as? JsonObject)?.get("font")) }
            .mapNotNull { element ->
                try {
                    documentJson.decodeFromJsonElement(FontRef.serializer(), element)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            .toSet()
    }

    fun delete(campaignId: String, key: DocKey) {
        workspace.delete(fileOf(campaignId, key))
    }

    /** Copies every document of [from] into [to] (a duplicated campaign); revisions are kept. */
    fun copyAll(from: String, to: String) =
        workspace.copyTree(
            workspace.resolve("campaigns", from, "documents"),
            workspace.resolve("campaigns", to).resolve("documents")
        )

    /** Key -> why the template could not lay that creative out. */
    fun failures(campaignId: String): Map<String, LayoutFailure> =
        workspace.readJson(failuresFile(campaignId), failuresSerializer) ?: emptyMap()

    /** Records or, with null, clears the failure of one key. */
    fun setFailure(campaignId: String, key: DocKey, failure: LayoutFailure?) {
        val updated = failures(campaignId).toMutableMap()

        if (failure == null)
            updated.remove(key.toString())
        else
            updated[key.toString()] = failure

        workspace.writeJsonAtomic(failuresFile(campaignId), updated.toMap(), failuresSerializer)
    }

    /** The file of the document [key] of [campaignId]; it need not exist. */
    private fun fileOf(campaignId: String, key: DocKey): Path = workspace.documentFile(campaignId, key.productId, key.formatId, key.locale)

    /** [fileOf] when that file exists, otherwise null. */
    private fun existingFile(campaignId: String, key: DocKey): Path? = fileOf(campaignId, key).takeIf { Files.isRegularFile(it) }

    /** The failures.json of [campaignId]. */
    private fun failuresFile(campaignId: String): Path = workspace.resolve("campaigns", campaignId, "failures.json")

    /** The key of a document file from its path under the documents folder: product/format/locale.json. */
    private fun keyOf(relative: Path): DocKey {
        val parts = relative.toList().map { it.toString() }

        return DocKey(parts[0], parts[1], parts[2].removeSuffix(".json"))
    }
}

/** The revision a document's JSON says, read without decoding the layers; 0 when it says none. */
private fun revisionIn(json: String): Long =
    (documentJson.parseToJsonElement(json) as? JsonObject)?.get("revision")?.jsonPrimitive?.long ?: 0L
