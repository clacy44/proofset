package io.github.clacy44.creative.studio.brand.store

import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.foldersHolding
import io.github.clacy44.creative.studio.workspace.nowIso
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.json.Json

/**
 * brands/<id>/brand.json (the pipeline's Brand, read as the pipeline reads it), kit.json (BrandKitMeta) and
 * fonts/brand.ttf.
 *
 * The kit's content is in brand.json and its revision is in kit.json, so they are two files that must be read and
 * written as one pair: a reader that takes the revision from one and the content from the other while a save is between
 * its two writes would label new content with the old revision (and an approval for the old revision would then count
 * for a picture drawn with the new kit). [write] and [consistently] share one lock for that. It is a leaf lock: it is
 * held only across the reading and writing of the two files' bytes (nothing is parsed or decoded under it: see
 * [readPair] and [loadKit]) and nothing that holds it asks for any other lock, so it cannot take part in a cycle with
 * the campaign locks, the brand's save lock or the render contexts' per-brand load mutex, whatever order those are
 * taken in.
 */
class BrandStore(private val ws: Workspace) {

    private val brandJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }
    private val studioPretty = Json(studioJson) { prettyPrint = true }
    private val pair = ReentrantLock()

    /**
     * Runs [read] with no save of a brand kit half done: what it reads from brand.json and kit.json is one saved pair.
     */
    fun <T> consistently(read: () -> T): T = pair.withLock(read)

    fun ids(): List<String> = foldersHolding(ws.resolve("brands"), "kit.json")

    fun exists(id: String): Boolean = Files.isRegularFile(ws.resolve("brands", id, "kit.json"))

    fun dir(id: String): Path = ws.brandDir(id)

    fun brandFile(id: String): Path = ws.resolve("brands", id, "brand.json")

    fun fontFile(id: String): Path = ws.resolve("brands", id, "fonts", "brand.ttf")

    fun readBrand(id: String): Brand? {
        val file = brandFile(id)

        if (!Files.isRegularFile(file))
            return null

        return parseBrand(Files.readString(file))
    }

    /** The brand of [id], or a 404 when there is no such kit. */
    fun requireBrand(id: String): Brand = readBrand(id) ?: throw notFound("There is no brand kit $id.")

    /** The pipeline's Brand from the text of a brand.json, read as the pipeline reads it. */
    fun parseBrand(text: String): Brand = Json.decodeFromString(Brand.serializer(), text)

    /**
     * The kit's kit.json as it is stored. Null when there is no such kit. A read never writes: a kit file with no
     * instance is given one when the workspace is opened ([openAll]).
     */
    fun readMeta(id: String): BrandKitMeta? = ws.readJson<BrandKitMeta>(kitFile(id))

    /**
     * Brings every kit of an older workspace to today's rules, once, when the workspace is opened: a kit file written
     * before kits had an instance is given one, and one written before it had a seal revision is given the seal that
     * its revision stood for (so an approval made before the change still counts). Nothing else (no read) changes a kit
     * file.
     */
    fun openAll(): List<String> = ids().filter { id ->
        consistently {
            val meta = ws.readJson<BrandKitMeta>(kitFile(id))

            if (meta != null && (meta.instance.isBlank() || meta.sealRevision == null)) {
                ws.writeJsonAtomic(
                    kitFile(id),
                    meta.copy(instance = meta.instance.ifBlank { newInstance() }, sealRevision = meta.seal)
                )
                true
            } else
                false
        }
    }

    /**
     * What the two files said at one moment: the text of brand.json (null when there is none) and the parsed kit.json.
     * Nothing is decoded under the lock.
     */
    class StoredKit(
        val brandText: String?,
        val meta: BrandKitMeta
    )

    /**
     * The pair, read as bytes under the pair lock and parsed after it is released; null when there is no such kit.
     * Never writes.
     */
    fun readPair(id: String): StoredKit? {
        val texts = consistently {
            val kit = kitFile(id)

            if (!Files.isRegularFile(kit))
                null
            else {
                val brandText = if (Files.isRegularFile(brandFile(id))) Files.readString(brandFile(id)) else null
                brandText to Files.readString(kit)
            }
        } ?: return null
        val (brandText, kitText) = texts

        return StoredKit(brandText, studioJson.decodeFromString(BrandKitMeta.serializer(), kitText))
    }

    /**
     * The kit that [brandText] (the brand.json half of a [readPair]) describes, loaded as the pipeline loads one, with
     * the logo and the font decoded through the decode gate. The kit is parsed from the text that was read, so nothing
     * is written to load it. The typography may name any family of [families]. Waits for the gate without holding a
     * thread (see [ImageGate.decodingOffThread]). Nothing here holds the pair lock.
     */
    suspend fun loadKit(id: String, brandText: String, families: List<FontFamilyInfo>): BrandKit =
        ImageGate.decodingOffThread { loadBrandKit(brandText, ws.brandDir(id), families) }

    /**
     * The text a brand.json would have for [brand]: what [write] stores, so that a candidate can be checked before it
     * is written.
     */
    fun brandText(brand: Brand): String = brandJson.encodeToString(Brand.serializer(), brand)

    /**
     * Writes brand.json then kit.json; each is replaced atomically, and the two together are one step to
     * [consistently].
     */
    fun write(id: String, brand: Brand, meta: BrandKitMeta) = consistently {
        // A kit always has an instance (the one it has, or a new one for a kit that is new) and a seal revision (the
        // one it says, else its revision).
        val withInstance = if (meta.instance.isNotBlank()) {
            meta
        } else {
            val storedInstance = ws.readJson<BrandKitMeta>(kitFile(id))?.instance?.takeIf { it.isNotBlank() }
            meta.copy(instance = storedInstance ?: newInstance())
        }

        val sealed = withInstance.copy(sealRevision = withInstance.seal)

        // One step: both go to the bucket, brand.json first, before either file on disk changes; a refusal puts back
        // what the bucket took.
        ws.writeAll(
            listOf(
                brandFile(id) to ws.encodeJson(brand, Brand.serializer(), brandJson),
                kitFile(id) to ws.encodeJson(sealed, BrandKitMeta.serializer(), studioPretty)
            ),
            inOrder = true
        )
    }

    /**
     * Moves the seal of the kit [id] to one more than [recorded], the seal the kit had when the change that moves it was
     * worked out (its revision stays), so that every approval and review made before counts no more, and gives back
     * the kit's meta before and after. It moves only while the stored seal is still at or below [recorded]: a seal that
     * has moved past it since has voided what this move would, so nothing is written and null is given, as it is when
     * there is no such kit. Called again with the same [recorded], it moves nothing. Call it with the kit's save lock
     * held.
     */
    fun moveSeal(id: String, recorded: Long): Pair<BrandKitMeta, BrandKitMeta>? = consistently {
        val before = ws.readJson<BrandKitMeta>(kitFile(id))

        if (before == null || before.seal > recorded)
            null
        else {
            val after = before.copy(sealRevision = recorded + 1, updatedAt = nowIso())

            ws.writeAll(listOf(kitFile(id) to ws.encodeJson(after, BrandKitMeta.serializer(), studioPretty)), inOrder = true)

            before to after
        }
    }

    /**
     * Puts the pair [stored] (as [readPair] read it) back, as one step to [consistently]: a kit that had no brand.json
     * has none again.
     */
    fun restore(id: String, stored: StoredKit) = consistently {
        val text = stored.brandText

        if (text != null)
            write(id, parseBrand(text), stored.meta)
        else {
            ws.delete(brandFile(id))
            ws.writeJsonAtomic(kitFile(id), stored.meta)
        }
    }

    /**
     * Gives the brand its own font: the bytes of [source] (a font file of the examples) become
     * brands/<id>/fonts/brand.ttf.
     */
    fun installFont(id: String, source: Path) = ws.writeBytes(fontFile(id), Files.readAllBytes(source))

    fun delete(id: String) = ws.deleteTree(ws.brandDir(id))

    private fun kitFile(id: String): Path = ws.resolve("brands", id, "kit.json")
}

/** A new kit instance: random, and never reused. */
fun newInstance(): String = UUID.randomUUID().toString()
