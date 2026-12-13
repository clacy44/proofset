package io.github.clacy44.creative.studio.asset.store

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.asset.image.InspectedImage
import io.github.clacy44.creative.studio.asset.image.extensionOf
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetFile
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetPage
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.childFolders
import io.github.clacy44.creative.studio.workspace.newId
import io.github.clacy44.creative.studio.workspace.nowIso
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory

/** What a new asset is called and filed under; the file facts come from the [InspectedImage]. */
data class AssetDraft(
    val name: String,
    val kind: AssetKind,
    val brandId: String,
    val campaignId: String? = null,
    val productId: String? = null,
    val tags: List<String> = emptyList(),
    val description: String = "",
    val status: AssetStatus = AssetStatus.ACTIVE,
    val fileName: String,
    val cutout: CutoutFacts? = null
)

/** The filters of GET /api/assets. [status] null means every status. */
data class AssetQuery(
    val brandId: String,
    val campaignId: String? = null,
    val productId: String? = null,
    val kind: AssetKind? = null,
    val status: AssetStatus? = AssetStatus.ACTIVE,
    val q: String? = null,
    val sort: AssetSort = AssetSort.NEWEST,
    val cursor: String? = null,
    val limit: Int = DEFAULT_ASSET_PAGE
)

enum class AssetSort { NEWEST, NAME }

const val DEFAULT_ASSET_PAGE = 60
const val MAX_ASSET_PAGE = 100

/**
 * The asset library (F.1): assets/<id>/asset.json, original.png|jpg (written once, never rewritten) and thumb.jpg. An
 * asset exists once its asset.json does, which is written last. The index of asset.json files is read from disk on
 * first use and kept in memory; the server is a single process, so every change goes through here.
 */
class AssetStore(private val ws: Workspace) {

    private val log = LoggerFactory.getLogger(AssetStore::class.java)
    private val index = ConcurrentHashMap<String, Asset>()
    private var loaded = false

    /**
     * The sha256 of every picture this workspace has held as a stand-in, remembered after the asset is deleted
     * (assets/standins.json): a stand-in is known by its bytes for the life of the workspace, so the same bytes
     * uploaded again are a stand-in again.
     */
    private val standIns = ConcurrentHashMap.newKeySet<String>()
    private val ledger get() = ws.resolve("assets", "standins.json")

    private fun ensureLoaded() {
        if (loaded)
            return

        synchronized(this) {
            if (loaded)
                return

            childFolders(ws.resolve("assets")).forEach { dir ->
                // One damaged asset.json must not hide the rest of the library; it is reported and skipped.
                val asset = try {
                    ws.readJson<Asset>(dir.resolve("asset.json"))
                } catch (e: SerializationException) {
                    log.warn(
                        "Skipping {}: asset.json is not valid ({})",
                        dir.fileName,
                        e.message?.lineSequence()?.first()
                    )
                    null
                }

                if (asset != null)
                    index[asset.id] = asset
            }
            ws.readJson<StandInLedger>(ledger)?.let { standIns += it.sha256 }

            val judged = bringToStandInRule()

            if (judged > 0)
                log.info("Marked {} picture(s) as stand-ins: the same bytes as, or made from, a stand-in.", judged)

            loaded = true
        }
    }

    /**
     * Done once, when the workspace is opened (never inside a request): the hashes of the stand-ins present are
     * remembered, then every asset is judged by the rule of [standInFlagged], so a workspace written by an earlier
     * build is right after one start. A stand-in whose original is gone and whose bytes were never remembered cannot be
     * known. Returns how many assets were newly flagged.
     */
    private fun bringToStandInRule(): Int {
        val before = standIns.size
        index.values
            .filter { it.provenance.placeholder }
            .forEach { standIns += it.file.sha256 }

        var flagged = 0
        var again = true

        while (again) {
            again = false

            for (asset in index.values.toList()) {
                if (asset.provenance.placeholder)
                    continue

                val madeFrom = asset.provenance.derivedFrom.any { index[it]?.provenance?.placeholder == true }
                val sameBytes = asset.file.sha256 in standIns

                if (!madeFrom && !sameBytes)
                    continue

                val marked = asset.copy(provenance = standInProvenance(asset.provenance, madeFrom))
                ws.writeJsonAtomic(ws.assetDir(asset.id).resolve("asset.json"), marked)
                index[asset.id] = marked
                standIns += asset.file.sha256
                flagged++
                again = true
            }
        }

        if (standIns.size != before)
            saveLedger()

        return flagged
    }

    @Synchronized
    private fun saveLedger() = ws.writeJsonAtomic(ledger, StandInLedger(standIns.sorted()))

    private fun standInProvenance(given: Provenance, madeFrom: Boolean): Provenance {
        val why = if (madeFrom) {
            "It is made from a stand-in picture, so it is a stand-in too."
        } else {
            "It is the same picture as a stand-in, so it is a stand-in too."
        }

        return given.copy(placeholder = true, note = listOfNotNull(given.note, why).joinToString(" "))
    }

    /** Brings the library to today's rules (see [bringToStandInRule]); called when the workspace is opened. */
    fun open() = ensureLoaded()

    fun get(id: String): Asset? {
        ensureLoaded()
        return index[id]
    }

    fun require(id: String): Asset = get(id) ?: throw notFound("There is no asset $id.")

    fun all(): List<Asset> {
        ensureLoaded()
        return index.values.toList()
    }

    fun originalPath(asset: Asset): Path = ws.resolve(
        "assets",
        asset.id,
        "original." + extensionOf(asset.file.mediaType)
    )

    fun thumbnailPath(asset: Asset): Path = ws.resolve("assets", asset.id, "thumb.jpg")

    fun readOriginal(asset: Asset): ByteArray = Files.readAllBytes(originalPath(asset))

    private val makingThumbnail = ConcurrentHashMap<String, Any>()

    /**
     * The asset's thumbnail. It is disposable, so one that has gone missing is made again from the original, by ONE
     * request: the others that ask meanwhile wait for it and read the finished file (the decoding goes through
     * [ImageGate]; a thumbnail is also never replaced by two requests at once, which Windows refuses). The file appears
     * whole or not at all, through [Workspace.writeBytes]. Blocking: call it on the IO dispatcher. No lock is held once
     * the bytes are in hand.
     */
    fun thumbnailBytes(asset: Asset): ByteArray {
        val path = thumbnailPath(asset)
        readIfThere(path)?.let { return it }

        val turn = makingThumbnail.computeIfAbsent(asset.id) { Any() }

        try {
            synchronized(turn) {
                readIfThere(path)?.let { return it } // another request made it while this one waited

                val made = inspectImage(readOriginal(asset)).thumbnail

                try {
                    ws.writeBytes(path, made)
                } catch (e: ObjectStoreException) {
                    // The thumbnail is disposable: a bucket that refuses it now does not stop the picture being shown,
                    // and it is made again the next time.
                    log.warn("The thumbnail of {} was made but could not be saved: {}", asset.id, e.message)
                }

                return made
            }
        } finally {
            makingThumbnail.remove(asset.id, turn)
        }
    }

    private fun readIfThere(path: Path): ByteArray? =
        try {
            if (Files.isRegularFile(path))
                Files.readAllBytes(path)
            else
                null
        } catch (_: NoSuchFileException) {
            null
        }

    /** The path brand.json uses for an asset's file, relative to brands/<brandId>/. */
    fun brandRelativePath(asset: Asset): String = "../../assets/${asset.id}/original.${extensionOf(asset.file.mediaType)}"

    /**
     * The stand-in flag travels (a picture drawn by the placeholder generator is blocked in review until a real one
     * replaces it): a new asset made from a flagged one (a duplicate, a picture generated from it as a reference) is
     * flagged, and so is an upload whose bytes are the same as those of a stand-in this workspace has ever held
     * (remembered by hash, also after that asset is deleted). Otherwise a copy of a stand-in would pass review as an
     * ordinary picture.
     */
    private fun standInFlagged(image: InspectedImage, given: Provenance): Provenance {
        if (given.placeholder)
            return given

        val madeFrom = given.derivedFrom.any { index[it]?.provenance?.placeholder == true }
        val sameBytes = image.sha256 in standIns

        if (!madeFrom && !sameBytes)
            return given

        return standInProvenance(given, madeFrom)
    }

    /**
     * Stores a new asset: the original (CREATE_NEW, so an existing id can never be overwritten), its thumbnail, then
     * asset.json.
     */
    fun create(draft: AssetDraft, image: InspectedImage, given: Provenance): Asset {
        ensureLoaded()

        val provenance = standInFlagged(image, given)
        val now = nowIso()
        var id: String

        do {
            id = newId("ast")
        } while (index.containsKey(id) || Files.exists(ws.assetDir(id)))

        val file = AssetFile(
            name = draft.fileName,
            mediaType = image.mediaType,
            width = image.width,
            height = image.height,
            bytes = image.bytes.size.toLong(),
            sha256 = image.sha256,
            hasAlpha = image.hasAlpha
        )
        val asset = Asset(
            id = id,
            name = draft.name,
            kind = draft.kind,
            brandId = draft.brandId,
            campaignId = draft.campaignId,
            productId = draft.productId,
            tags = draft.tags,
            description = draft.description,
            status = draft.status,
            file = file,
            provenance = provenance,
            cutout = draft.cutout,
            createdAt = now,
            updatedAt = now
        )

        val dir = ws.assetDir(id)

        try {
            ws.createBytes(originalPath(asset), image.bytes)
            ws.createBytes(thumbnailPath(asset), image.thumbnail)
            ws.writeJsonAtomic(dir.resolve("asset.json"), asset)
        } catch (e: Exception) {
            // What was stored of it goes again, from the bucket and from the folder; if that fails too, the first
            // failure is the one that is thrown.
            try {
                ws.deleteTree(dir)
            } catch (cleanup: Exception) {
                e.addSuppressed(cleanup)
            }

            throw e
        }

        if (provenance.placeholder && standIns.add(image.sha256))
            saveLedger()

        index[id] = asset

        return asset
    }

    /** Rewrites asset.json (the file itself never changes) and the in-memory copy. */
    @Synchronized
    fun update(asset: Asset): Asset {
        ensureLoaded()

        val updated = asset.copy(updatedAt = nowIso())
        ws.writeJsonAtomic(ws.assetDir(asset.id).resolve("asset.json"), updated)
        index[asset.id] = updated

        return updated
    }

    /**
     * Reads the asset, applies [change] and saves it as one step, so two requests changing one asset cannot lose each
     * other's edit.
     */
    @Synchronized
    fun modify(id: String, change: (Asset) -> Asset): Asset = update(change(require(id)))

    fun delete(id: String) {
        ensureLoaded()
        ws.deleteTree(ws.assetDir(id))
        index.remove(id)
    }

    /** One page of the library: filtered, sorted (ties broken by id so pages never overlap) and cut at the cursor. */
    fun query(query: AssetQuery): AssetPage {
        val needle = query.q?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val matches = all().asSequence()
            .filter { it.brandId == query.brandId }
            .filter { query.campaignId == null || it.campaignId == query.campaignId }
            .filter { query.productId == null || it.productId == query.productId }
            .filter { query.kind == null || it.kind == query.kind }
            .filter { query.status == null || it.status == query.status }
            .filter { needle == null || matchesText(it, needle) }
            .toList()

        val sorted = when (query.sort) {
            AssetSort.NEWEST -> matches.sortedWith(compareByDescending<Asset> { it.createdAt }.thenBy { it.id })
            AssetSort.NAME -> matches.sortedWith(compareBy<Asset> { it.name.lowercase() }.thenBy { it.id })
        }

        val start = decodeCursor(query.cursor)
        val page = sorted.drop(start).take(query.limit)
        val next = if (start + page.size < sorted.size) encodeCursor(start + page.size) else null

        return AssetPage(page, next)
    }

    private fun matchesText(asset: Asset, needle: String): Boolean =
        listOfNotNull(asset.name, asset.description, asset.provenance.prompt, asset.provenance.creativePrompt)
            .plus(asset.tags)
            .any { it.lowercase().contains(needle) }

    private fun encodeCursor(offset: Int): String = Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString("o:$offset".toByteArray())

    private fun decodeCursor(cursor: String?): Int {
        if (cursor.isNullOrEmpty())
            return 0

        val text = try {
            String(Base64.getUrlDecoder().decode(cursor))
        } catch (_: IllegalArgumentException) {
            throw badRequest("The \"cursor\" parameter is not valid.")
        }

        val offset = text
            .removePrefix("o:")
            .takeIf { text.startsWith("o:") }
            ?.toIntOrNull()
            ?.takeIf { it >= 0 }

        return offset ?: throw badRequest("The \"cursor\" parameter is not valid.")
    }
}

/** assets/standins.json: the hashes of the pictures this workspace has held as stand-ins. */
@Serializable
data class StandInLedger(val sha256: List<String> = emptyList())
