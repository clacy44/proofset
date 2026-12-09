package io.github.clacy44.creative.studio.document.store

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.revisionConflict
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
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
class DocumentStore(private val ws: Workspace) {
    fun keys(campaignId: String): List<DocKey> {
        val root = ws.resolve("campaigns", campaignId, "documents")
        if (!Files.isDirectory(root)) return emptyList()
        return Files.walk(root, 3).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }.map { file ->
                val parts = root.relativize(file).toList().map { it.toString() }
                DocKey(parts[0], parts[1], parts[2].removeSuffix(".json"))
            }.toList()
        }.sortedBy { it.toString() }
    }

    fun exists(campaignId: String, key: DocKey): Boolean = Files.isRegularFile(
        ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
    )

    fun read(campaignId: String, key: DocKey): CreativeDocument? {
        val file = ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
        return if (Files.isRegularFile(file)) decodeDocument(Files.readString(file)) else null
    }

    /**
     * The stored revision and the sha256 of the saved file's bytes, from one read; null when there is no such document.
     */
    fun stamp(campaignId: String, key: DocKey): DocStamp? {
        val file = ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
        if (!Files.isRegularFile(file)) return null
        val bytes = Files.readAllBytes(file)
        val revision = (documentJson.parseToJsonElement(String(bytes, Charsets.UTF_8)) as? JsonObject)?.get("revision")?.jsonPrimitive?.long ?: 0L
        return DocStamp(revision, sha256Hex(bytes))
    }

    /** The document with its [DocStamp], from one read of the file, so the two always describe the same bytes. */
    fun readStamped(campaignId: String, key: DocKey): Pair<CreativeDocument, DocStamp>? {
        val file = ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
        if (!Files.isRegularFile(file)) return null
        val bytes = Files.readAllBytes(file)
        val document = decodeDocument(String(bytes, Charsets.UTF_8))
        return document to DocStamp(document.revision, sha256Hex(bytes))
    }

    /** The stored revision, read without decoding the layers; null when there is no such document. */
    fun revision(campaignId: String, key: DocKey): Long? {
        val file = ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
        if (!Files.isRegularFile(file)) return null
        val tree = documentJson.parseToJsonElement(Files.readString(file)) as? JsonObject
        return tree?.get("revision")?.jsonPrimitive?.long ?: 0L
    }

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
        if (baseRevision != null && current != null && current != baseRevision) throw revisionConflict(current)
        val saved = document.copy(revision = (current ?: 0L) + 1)
        ws.writeJsonAtomic(
            ws.documentFile(campaignId, key.productId, key.formatId, key.locale),
            saved,
            CreativeDocument.serializer(),
            pretty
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
            if (item.baseRevision != null && current != null && current != item.baseRevision) throw revisionConflict(current)
            ws.documentFile(campaignId, item.key.productId, item.key.formatId, item.key.locale) to ws.encodeJson(item.document.copy(revision = (current ?: 0L) + 1), CreativeDocument.serializer(), pretty)
        }
        ws.writeAll(saved)
    }

    /**
     * The asset references (image and logo layers) of one document, read from the raw JSON so a newer layer type cannot
     * hide one.
     */
    fun assetRefs(campaignId: String, key: DocKey): Set<String> {
        val file = ws.documentFile(campaignId, key.productId, key.formatId, key.locale)
        if (!Files.isRegularFile(file)) return emptySet()
        val layers = (documentJson.parseToJsonElement(Files.readString(file)) as? JsonObject)?.get("layers") as? JsonArray ?: return emptySet()
        return layers.mapNotNull { ((it as? JsonObject)?.get("asset") as? JsonPrimitive)?.contentOrNull }.toSet()
    }

    fun delete(campaignId: String, key: DocKey) {
        ws.delete(ws.documentFile(campaignId, key.productId, key.formatId, key.locale))
    }

    /** Copies every document of [from] into [to] (a duplicated campaign); revisions are kept. */
    fun copyAll(from: String, to: String) =
        ws.copyTree(ws.resolve("campaigns", from, "documents"), ws.resolve("campaigns", to).resolve("documents"))

    /** Key -> why the template could not lay that creative out. */
    fun failures(campaignId: String): Map<String, LayoutFailure> =
        ws.readJson(ws.resolve("campaigns", campaignId, "failures.json"), failuresSerializer) ?: emptyMap()

    /** Records or, with null, clears the failure of one key. */
    fun setFailure(campaignId: String, key: DocKey, failure: LayoutFailure?) {
        val updated = failures(campaignId).toMutableMap()
        if (failure == null) updated.remove(key.toString()) else updated[key.toString()] = failure
        ws.writeJsonAtomic(ws.resolve("campaigns", campaignId, "failures.json"), updated.toMap(), failuresSerializer)
    }
}
