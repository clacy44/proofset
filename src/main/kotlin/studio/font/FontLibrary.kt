package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.render.text.BRAND_FAMILY
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.font.inspect.FontFace
import io.github.clacy44.creative.studio.font.inspect.FontRefusal
import io.github.clacy44.creative.studio.font.inspect.checkFontFile
import io.github.clacy44.creative.studio.font.inspect.clashingFont
import io.github.clacy44.creative.studio.font.inspect.parseFont
import io.github.clacy44.creative.studio.font.model.AddedFont
import io.github.clacy44.creative.studio.font.model.AddedFontAnswer
import io.github.clacy44.creative.studio.font.model.AddedFontFile
import io.github.clacy44.creative.studio.font.model.AddedFontView
import io.github.clacy44.creative.studio.font.model.FontImpact
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.model.FontState
import io.github.clacy44.creative.studio.font.model.MAX_ADDED_FONTS
import io.github.clacy44.creative.studio.font.model.answerOf
import io.github.clacy44.creative.studio.font.model.viewOf
import io.github.clacy44.creative.studio.font.store.FontStore
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.newId
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.Font
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val DIGEST_LOG_LENGTH = 16

/** What was seen of a font file when its digest was last checked: if neither changed, the digest is taken as still true. */
private data class FileStamp(
    val size: Long,
    val modified: Long
)

/**
 * A font an add stored, and what it changed ([impacts] is null when that could not be worked out: the font stays pending),
 * with the seal each of those kits had when that was worked out ([seals]).
 */
private class StoredFont(
    val font: AddedFont,
    val impacts: List<FontImpact>?,
    val seals: Map<String, Long>
)

/** What a font changes in the kits, and the seal each of those kits had when that was worked out. */
private class Impacts(
    val impacts: List<FontImpact>,
    val seals: Map<String, Long>
)

/**
 * The fonts people added, for the studio and for each brand kit: what is added and removed, and what the renderer and the
 * brand kit's check are given.
 *
 * One mutex serializes every add and remove. A reader (a render context being built, a list) never waits for it: it
 * reads the index and the files as they are, and a change that lands while it reads is seen by its [generation] moving.
 *
 * The order in which locks are taken, so that none waits in a circle: a brand kit's save lock (the campaign lock named
 * by brandLockName) is taken first, by a save, and a save never asks for this mutex (it only reads [generation]); this
 * mutex is taken next, by an add or a remove; the checks a remove makes under it, and the impact an add works out under
 * it, take a brand's load mutex, and that one takes the pair lock of the brand store last, which asks for nothing. Nothing that holds a campaign lock, the pair
 * lock or a load mutex asks for this mutex.
 *
 * Each file is parsed once per process, whatever number of registries hold it, and its digest is checked whenever a
 * file has changed: a file that is gone, cannot be read, or is no longer the file that was added is "missing": it is
 * listed so, it is not served, and it is not drawn by a render context built after the loss. A render context that was
 * built before the file was lost keeps drawing the face it holds until that kit's context is built again, which a
 * save of the kit, any change of the added fonts and a restart each cause.
 */
class FontLibrary(
    private val store: FontStore,
    private val brands: BrandStore,
    /** What turns a checked file into a font and proves it by drawing; the JDK's font reader is behind it. */
    private val parse: (bytes: ByteArray, family: String) -> Font = ::parseFont
) : AddedFonts {

    private val mutex = Mutex()
    private val published = AtomicLong()
    private val faces = ConcurrentHashMap<String, Font>()
    private val verified = ConcurrentHashMap<String, FileStamp>()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val settling = ConcurrentHashMap.newKeySet<String>()

    override val generation: Long get() = published.get()

    override fun registerInto(registry: FontRegistry, brandId: String?) = register(registry, brandId, null, null)

    override fun families(brandId: String?): List<FontFamilyInfo> = scopesOf(brandId).flatMap { scope ->
        store.index(scope)
            .filter { load(scope, it) != null }
            .groupBy { it.family.lowercase() }
            .values
            .map { records -> FontFamilyInfo(records.first().family, records.map { it.weight }.distinct().sorted(), scope.source) }
    }

    /** The fonts of [scope], each with whether its file can be used. */
    fun views(scope: FontScope): List<AddedFontView> = store.index(scope).map { font ->
        viewOf(font, if (load(scope, font) != null) FontState.READY else FontState.MISSING)
    }

    /**
     * The file of the added font of [family] (matched without regard to case) in exactly [weight], upright, that can be
     * drawn: the studio's first, then that of the brand kit [brandId] when it is given. Null when there is none.
     */
    fun file(brandId: String?, family: String, weight: Int): AddedFontFile? {
        for (scope in scopesOf(brandId)) {
            val font = store.index(scope).firstOrNull { it.family.equals(family, ignoreCase = true) && it.weight == weight && !it.italic }

            if (font == null || load(scope, font) == null)
                continue

            val bytes = store.readFile(scope, font.id)

            if (bytes != null && sha256Hex(bytes) == font.sha256)
                return AddedFontFile(font, bytes)
        }

        return null
    }

    /**
     * Adds the font file [bytes] to [scope] and answers with the kits whose creatives it draws with another face. In this
     * order: a font that an earlier add left pending is settled ([settlePending]); the file is checked in plain Kotlin
     * ([checkFontFile]); then the refusals that need only what the file says of
     * itself and its digest (the name rules, a file or a weight already added, the limit) are applied, so that a file
     * refused for one of them never reaches the JDK's font reader; only a file that passes is given to that reader, off the
     * calling thread; then, with no other add or remove running, the refusals are applied again (an add may have landed
     * meanwhile), the kit must still exist, the file and the index are written (the font is pending), the change is
     * published, and [impact] says what it changed, the seal each of those kits has being read before and kept in the
     * record; then, with the mutex released, [settle] is given that (it moves the seal of each kit, once, and tells the
     * production code) and the font is no longer pending. A refusal is thrown as an
     * [ApiException] and nothing is stored. Once the font is stored it is never refused: when [impact] or [settle] fail the
     * failure is logged, the font stays pending, and the next add, removal or start settles it again.
     */
    suspend fun add(
        scope: FontScope,
        bytes: ByteArray,
        impact: suspend (FontChange) -> List<FontImpact> = { emptyList() },
        settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit = { _, _ -> }
    ): AddedFontAnswer {
        settlePending(impact, settle)

        val fontId = newId("font")

        try {
            val face = checkFontFile(bytes)
            val digest = withContext(Dispatchers.IO) {
                val computed = sha256Hex(bytes)

                refusalFor(scope, face, computed, store.index(scope))?.let { throw it }

                computed
            }
            val font = ImageGate.decodingOffThread { parse(bytes, face.family) }

            val stored = try {
                mutex.withLock { withContext(Dispatchers.IO) { storeFont(scope, fontId, bytes, face, digest, font, impact) } }
            } catch (e: Throwable) {
                // Whatever stopped the add (a refusal, a failure, a cancellation seen as the work returns) lets go of the claim.
                settling.remove(fontId)

                throw e
            }

            return settled(scope, stored, settle)
        } catch (e: FontRefusal) {
            serverLog.info("Refused a font file ({} bytes): {}.", bytes.size, e.reason)

            throw e.toApi()
        }
    }

    /** The font [stored] by an add, once what it changed is settled when that is known; the answer names what it changed. */
    private suspend fun settled(
        scope: FontScope,
        stored: StoredFont,
        settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit
    ): AddedFontAnswer {
        val font = stored.font
        val impacts = stored.impacts

        try {
            if (impacts != null) {
                settle(impacts, stored.seals)
                clearPending(scope, font.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.warn("The font {} {} was added, but what it changes in the brand kits was not settled: {}.", font.family, font.weight, e.javaClass.simpleName)
        } finally {
            settling.remove(font.id)
        }

        return answerOf(viewOf(font, FontState.READY), impacts.orEmpty())
    }

    /**
     * Removes the font [fontId] of [scope] when [refusal] has nothing against it, and never changes what a picture is
     * drawn with unseen. In this order, with every add and remove held back: [refusal] looks at the change; [checked] is
     * called (it is the point between the look and the change); the index is rewritten and the change published; [refusal]
     * looks again, because a save may have landed since the first look; if it now refuses, the font is put back and
     * published again, and the refusal is thrown. When the second look fails in any other way, the font is put back and
     * published again as well, and the failure is thrown. Only then is the file deleted. A font that an earlier add left
     * pending is settled first ([settlePending], with [impact] and [settle]).
     */
    suspend fun remove(
        scope: FontScope,
        fontId: String,
        refusal: suspend (FontChange) -> ApiException?,
        checked: suspend () -> Unit = {},
        impact: suspend (FontChange) -> List<FontImpact> = { emptyList() },
        settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit = { _, _ -> }
    ) {
        settlePending(impact, settle)

        mutex.withLock {
            withContext(Dispatchers.IO) {
                val records = store.index(scope)
                val font = records.firstOrNull { it.id == fontId } ?: throw notFound("There is no added font $fontId.")

                refusal(pendingChange(scope, font))?.let { throw it }

                checked()

                store.writeIndex(scope, records - font)
                published.incrementAndGet()

                val late = try {
                    refusal(madeChange(scope, font))
                } catch (e: Throwable) {
                    putBack(scope, records, e)

                    throw e
                }

                if (late != null) {
                    putBack(scope, records, late)

                    throw late
                }

                store.deleteFile(scope, font.id)
                faces.remove(font.sha256)
                verified.remove(store.fileOf(scope, font.id).toString())
                warned.remove(font.id)
                serverLog.info("Removed the font {} {} from {}.", font.family, font.weight, where(scope))
            }
        }
    }

    /** Writes [records] as the index of [scope] again and publishes the change; a failure to do so is added to [reason]. */
    private fun putBack(scope: FontScope, records: List<AddedFont>, reason: Throwable) {
        try {
            store.writeIndex(scope, records)
        } catch (e: Exception) {
            reason.addSuppressed(e)
        } finally {
            published.incrementAndGet()
        }
    }

    /**
     * [font] added to an index that names it already: what a kit drew with a moment ago (without the font), and what it
     * draws with now.
     */
    private fun addedChange(scope: FontScope, font: AddedFont) = FontChange(
        scope = scope,
        removed = font,
        before = { brandId -> registryOf(brandId, null, font.id) },
        after = { brandId -> registryOf(brandId, null, null) }
    )

    /**
     * Settles every font that is still pending (an add that stopped before its end, in this process or an earlier one).
     * A font that another settling holds (the add that stored it is still at it) is left to that one. A kit whose seal
     * was recorded for a font by an earlier try is settled from that record, so it is not moved again.
     */
    suspend fun settlePending(
        impact: suspend (FontChange) -> List<FontImpact>,
        settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit
    ) {
        val pending = withContext(Dispatchers.IO) {
            val scopes = listOf(FontScope.Studio) + store.kitsWithFonts().filter { brands.exists(it) }.map { FontScope.Kit(it) }

            scopes.flatMap { scope -> store.index(scope).filter { it.pending && it.id !in settling }.map { scope to it } }
        }

        for ((scope, font) in pending) {
            if (!settling.add(font.id))
                continue

            try {
                val found = impactsOf(scope, font, impact)

                if (found.seals != font.sealsRead)
                    keepSeals(scope, font.id, found.seals)

                settle(found.impacts, found.seals)
                clearPending(scope, font.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                serverLog.warn("The font {} {} is still pending: {}.", font.family, font.weight, e.javaClass.simpleName)
            } finally {
                settling.remove(font.id)
            }
        }
    }

    /** Marks the record [fontId] of [scope] as settled, with every add and remove held back; a record that is gone stays gone. */
    private suspend fun clearPending(scope: FontScope, fontId: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val records = store.index(scope)

                if (records.any { it.id == fontId && it.pending })
                    store.writeIndex(scope, records.map { if (it.id == fontId) it.copy(pending = false, sealsRead = emptyMap()) else it })
            }
        }
    }

    /** Keeps [seals] in the record [fontId] of [scope] while it is pending, with every add and remove held back. */
    private suspend fun keepSeals(scope: FontScope, fontId: String, seals: Map<String, Long>) {
        mutex.withLock { withContext(Dispatchers.IO) { writeSeals(scope, fontId, seals) } }
    }

    private fun writeSeals(scope: FontScope, fontId: String, seals: Map<String, Long>) {
        val records = store.index(scope)

        if (records.any { it.id == fontId && it.pending })
            store.writeIndex(scope, records.map { if (it.id == fontId) it.copy(sealsRead = seals) else it })
    }

    /**
     * What [font] changes in the kits, as [impact] works it out, with the seal each of those kits had before that was
     * worked out; a seal an earlier try recorded in the record of [font] stands in place of a newer one.
     */
    private suspend fun impactsOf(scope: FontScope, font: AddedFont, impact: suspend (FontChange) -> List<FontImpact>): Impacts {
        val read = withContext(Dispatchers.IO) { sealsOf(scope) + font.sealsRead }
        val impacts = impact(addedChange(scope, font))

        return Impacts(impacts, read.filterKeys { kit -> impacts.any { it.brandId == kit } })
    }

    /** The seal of each brand kit that sees the fonts of [scope]. */
    private fun sealsOf(scope: FontScope): Map<String, Long> {
        val kits = when (scope) {
            FontScope.Studio -> brands.ids()
            is FontScope.Kit -> listOf(scope.brandId)
        }

        return kits.mapNotNull { kit -> brands.readMeta(kit)?.let { kit to it.seal } }.toMap()
    }

    /** [font] taken away from an index that still names it: what a kit draws with now, and without the font. */
    private fun pendingChange(scope: FontScope, font: AddedFont) = FontChange(
        scope = scope,
        removed = font,
        before = { brandId -> registryOf(brandId, null, null) },
        after = { brandId -> registryOf(brandId, null, font.id) }
    )

    /** [font] taken away from the index already: what a kit drew with a moment ago (counting the font), and what it draws with now. */
    private fun madeChange(scope: FontScope, font: AddedFont) = FontChange(
        scope = scope,
        removed = font,
        before = { brandId -> registryOf(brandId, scope to font, null) },
        after = { brandId -> registryOf(brandId, null, null) }
    )

    /**
     * Stores the file and the (pending) record of an add and publishes it, then asks [impact] what it changed and keeps
     * the seal of each of those kits, as it was before, in the record. The font is claimed as settling before the index
     * names it, so that no other settling takes it up while this add is at it.
     */
    private suspend fun storeFont(
        scope: FontScope,
        fontId: String,
        bytes: ByteArray,
        face: FontFace,
        digest: String,
        font: Font,
        impact: suspend (FontChange) -> List<FontImpact>
    ): StoredFont {
        if (scope is FontScope.Kit && !brands.exists(scope.brandId))
            throw notFound("There is no brand kit ${scope.brandId}.")

        val existing = store.index(scope)

        refusalFor(scope, face, digest, existing)?.let { throw it }

        val family = existing.firstOrNull { it.family.equals(face.family, ignoreCase = true) }?.family ?: face.family
        val added = AddedFont(
            id = fontId,
            family = family,
            weight = face.weight,
            italic = false,
            sha256 = digest,
            bytes = bytes.size,
            addedAt = nowIso(),
            rightsConfirmed = true,
            pending = true
        )

        settling.add(added.id)
        store.add(scope, added, bytes)
        faces[digest] = font
        published.incrementAndGet()
        serverLog.info(
            "Added the font {} {} ({} bytes, sha256 {}) to {}.",
            added.family,
            added.weight,
            bytes.size,
            digest.take(DIGEST_LOG_LENGTH),
            where(scope)
        )

        val found = try {
            impactsOf(scope, added, impact).also { if (it.seals.isNotEmpty()) writeSeals(scope, added.id, it.seals) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.warn("The font {} {} was added, but what it changes could not be worked out: {}.", added.family, added.weight, e.javaClass.simpleName)

            null
        }

        return StoredFont(added, found?.impacts, found?.seals.orEmpty())
    }

    /** What stands against adding [face] with [digest] to [scope] where [existing] is already added, or null. */
    private fun refusalFor(scope: FontScope, face: FontFace, digest: String, existing: List<AddedFont>): FontRefusal? {
        val family = face.family

        if (family.equals(BRAND_FAMILY, ignoreCase = true))
            return clashingFont("reserved_name", "\"brand\" is a name the studio keeps for a brand kit's own font file, so a font with that name cannot be added.")

        bundledFonts().families().firstOrNull { it.family.equals(family, ignoreCase = true) }?.let {
            return clashingFont("bundled_name", "${it.family} is one of the studio's own fonts, so a font with that name cannot be added.")
        }

        otherScopeRefusal(scope, family)?.let { return it }

        existing.firstOrNull { it.sha256 == digest }?.let {
            return clashingFont("file_taken", "This file is already added, as ${it.family}, weight ${it.weight}.")
        }

        existing.firstOrNull { it.family.equals(family, ignoreCase = true) && it.weight == face.weight }?.let {
            return clashingFont("weight_taken", "${it.family}, weight ${it.weight}, is already added. Remove it first to replace it.")
        }

        if (existing.size >= MAX_ADDED_FONTS)
            return clashingFont("limit", "There are $MAX_ADDED_FONTS added fonts here, the most the studio keeps. Remove one before adding another.")

        return null
    }

    /** A family lives in one scope only: a brand kit cannot add one the studio has, and the studio cannot add one a kit has. */
    private fun otherScopeRefusal(scope: FontScope, family: String): FontRefusal? {
        if (scope is FontScope.Kit) {
            val studio = store.index(FontScope.Studio).firstOrNull { it.family.equals(family, ignoreCase = true) } ?: return null

            return clashingFont("studio_has_family", "${studio.family} is one of the studio's added fonts; every brand kit can use it already.")
        }

        val owners = store.kitsWithFonts().filter { kit ->
            brands.exists(kit) && store.index(FontScope.Kit(kit)).any { it.family.equals(family, ignoreCase = true) }
        }

        if (owners.isEmpty())
            return null

        val names = owners.map { brands.readMeta(it)?.name ?: it }
        val others = names.dropLast(1).joinToString(", ")
        val subject = if (names.size == 1) "${names.single()} has its" else "$others and ${names.last()} have their"

        return clashingFont("kit_has_family", "$subject own font named $family. Remove it there first, or add this font to a brand kit instead.")
    }

    private fun scopesOf(brandId: String?): List<FontScope> = listOfNotNull(FontScope.Studio, brandId?.let { FontScope.Kit(it) })

    /** The fonts that can be drawn for [brandId] as a registry; [extra] is counted though its index lacks it, [skip] is left out. */
    private fun registryOf(brandId: String, extra: Pair<FontScope, AddedFont>?, skip: String?): FontRegistry =
        bundledFonts().also { register(it, brandId, extra, skip) }

    private fun register(registry: FontRegistry, brandId: String?, extra: Pair<FontScope, AddedFont>?, skip: String?) {
        for (scope in scopesOf(brandId)) {
            val records = store.index(scope).filter { it.id != skip } + listOfNotNull(extra?.takeIf { it.first == scope }?.second)

            for (font in records) {
                val loaded = load(scope, font) ?: continue
                registry.register(font.family, font.weight, font.italic, loaded, scope.source)
            }
        }
    }

    /** The parsed font of the record, or null (and a warning, once) when its file is missing or is not the file that was added. */
    private fun load(scope: FontScope, font: AddedFont): Font? {
        val file = store.fileOf(scope, font.id)

        val stamp = try {
            FileStamp(Files.size(file), Files.getLastModifiedTime(file).toMillis())
        } catch (_: IOException) {
            return missing(font)
        }

        val parsed = faces[font.sha256]

        if (parsed != null && verified[file.toString()] == stamp)
            return parsed

        val bytes = store.readFile(scope, font.id)

        if (bytes == null || sha256Hex(bytes) != font.sha256)
            return missing(font)

        val loaded = parsed ?: try {
            parse(bytes, checkFontFile(bytes).family)
        } catch (_: FontRefusal) {
            return missing(font)
        }

        faces[font.sha256] = loaded
        verified[file.toString()] = stamp
        warned.remove(font.id)

        return loaded
    }

    private fun missing(font: AddedFont): Font? {
        if (warned.add(font.id))
            serverLog.warn("The added font {} {} ({}) is missing its file or its file has changed; it is not drawn.", font.family, font.weight, font.id)

        return null
    }

    private fun where(scope: FontScope): String = when (scope) {
        FontScope.Studio -> "the studio"
        is FontScope.Kit -> "brand kit ${scope.brandId}"
    }
}
