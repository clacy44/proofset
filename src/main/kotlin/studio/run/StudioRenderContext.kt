package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.missingBrandKit
import io.github.clacy44.creative.studio.model.BrandKitMeta
import io.github.clacy44.creative.studio.model.seal
import io.github.clacy44.creative.studio.review.BrandStamp
import io.github.clacy44.creative.studio.store.AssetStore
import io.github.clacy44.creative.studio.store.BrandStore
import io.github.clacy44.creative.pipeline.document.LogoVariant
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.render.BrandTokens
import io.github.clacy44.creative.pipeline.render.DecodedImageCache
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.bundledFonts
import io.github.clacy44.creative.studio.api.ApiException
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Everything the renderer needs for one brand kit at one revision: its tokens (logo references are asset ids), the
 * bundled fonts plus the kit's own font as family "brand", and an [ImageSource] over the asset library. Immutable; a
 * new revision is a new one.
 */
class BrandRender(
    val brandId: String,
    val meta: BrandKitMeta,
    val tokens: BrandTokens,
    val fonts: FontRegistry,
    val images: ImageSource,
    /** The loaded kit (logo picture, font, colours, legal word lists), for the pipeline run and for review. */
    val kit: BrandKit
) {
    /**
     * The kit's save revision: it moves on every save that writes, and decides whether a cached context is still the
     * saved kit.
     */
    val revision: Long get() = meta.revision

    /**
     * The kit's seal revision: part of every cache key and of every ETag, and what reviews and approvals are sealed to.
     */
    val seal: Long get() = meta.seal

    /**
     * Which kit and which seal of it: what a review or an approval is sealed to, and what every picture cache is keyed
     * by.
     */
    val stamp: BrandStamp get() = BrandStamp(meta.instance, meta.seal)

    /**
     * True when this context was built from the kit as it is saved now: the same kit (instance) and the same save
     * (revision), not just the same seal.
     */
    fun isOf(instance: String, revision: Long): Boolean = meta.instance == instance && meta.revision == revision

    fun context(locale: String): RenderContext = RenderContext(tokens, fonts, images, Locale.forLanguageTag(locale))
}

/**
 * The render context per brand (A.3). A brand's context is built once and reused until its kit changes revision;
 * decoded pictures are shared by every brand through one [DecodedImageCache], keyed by asset id (an asset's file never
 * changes). [tokensFor] is the studio's seam for the brand tokens; [fonts] makes a fresh registry of the bundled
 * families.
 */
class StudioRenderContexts(
    private val brands: BrandStore,
    private val assets: AssetStore,
    private val tokensFor: (kit: BrandKit, revision: Long) -> BrandTokens,
    private val fonts: () -> FontRegistry = ::bundledFonts,
    private val images: DecodedImageCache = DecodedImageCache()
) {
    private val cache = ConcurrentHashMap<String, BrandRender>()
    private val loading = ConcurrentHashMap<String, Mutex>()

    /**
     * The context for [brandId]; 409 brand_kit_missing when there is no such kit, 422 with the pipeline's own problems
     * when the kit does not load. A cached context is returned at once; a kit that has to be loaded blocks the calling
     * thread while it waits for the decode gate, so a caller that is on a request thread or a compute thread calls
     * [forBrandSuspending] (or [warm]) first.
     */
    fun forBrand(brandId: String): BrandRender {
        cached(brandId)?.let { return it }
        return runBlocking { forBrandSuspending(brandId) }
    }

    private fun cached(brandId: String): BrandRender? {
        val seen = brands.readMeta(brandId) ?: throw missingBrandKit(brandId)
        // A cached context was built from one saved pair (below), so it is as consistent as a fresh one. It is the same
        // kit only when the instance is the same as well: a kit deleted and made again under the same id starts at
        // revision 0 once more. The test is the save (revision), not the seal: a save that only changed words nothing
        // draws still replaces a context whose kit text is old.
        return cache[brandId]?.takeIf { it.isOf(seen.instance, seen.revision) }
    }

    /**
     * [forBrand] that waits for the decode gate as a suspended coroutine, holding no thread, and decodes on the IO
     * dispatcher.
     */
    suspend fun forBrandSuspending(brandId: String): BrandRender {
        cached(brandId)?.let { return it }
        // One load of a brand at a time. Lock order: this brand's mutex, then (briefly, holding no suspension) the
        // store's leaf lock, then the decode gate; nothing holding the leaf lock or the gate asks for the mutex.
        return loading.computeIfAbsent(brandId) { Mutex() }.withLock {
            // The two files are read again, together, with no save half done: the revision above may belong to a save
            // that has written brand.json and not yet kit.json. Only their bytes are read under the pair lock; the kit
            // is parsed and its logo decoded after it is released, from the text that was read.
            val stored = brands.readPair(brandId) ?: throw missingBrandKit(brandId)
            cache[brandId]?.takeIf { it.isOf(stored.meta.instance, stored.meta.revision) }?.let { return@withLock it }
            load(brandId, stored).also { cache[brandId] = it }
        }
    }

    /**
     * Makes the brand's context ready (see [forBrandSuspending]) without a thread waiting; a kit that is missing or
     * does not load is left for the caller's own call to report.
     */
    suspend fun warm(brandId: String?) {
        if (brandId == null) return
        try {
            forBrandSuspending(brandId)
        } catch (e: ApiException) {
            // reported by the call that needs the kit
        }
    }

    /** Forgets the brand's context, for a change the revision does not show (a font file replaced in place, say). */
    fun invalidate(brandId: String) {
        cache.remove(brandId)
    }

    private suspend fun load(brandId: String, stored: BrandStore.StoredKit): BrandRender {
        val meta = stored.meta
        val kit = try {
            brands.loadKit(
                brandId,
                stored.brandText ?: throw InvalidInputException("brand kit", listOf("brand.json is missing"))
            )
        } catch (e: InvalidInputException) {
            // A kit read that overlapped the kit's delete finds its files gone: that is the kit being missing, not a
            // kit that does not load.
            if (!brands.exists(brandId)) throw missingBrandKit(brandId)
            throw invalid("The brand kit ${meta.name} cannot be used to draw.", e.problems)
        }
        val given = tokensFor(kit, meta.seal)
        // The references the renderer asks the image source for are asset ids, so a logo is drawn from the kit's own
        // asset.
        val primary = meta.logoAssets[LogoVariant.PRIMARY]
        val logos = given.logos.mapValues { (variant, ref) -> meta.logoAssets[variant] ?: primary ?: ref }
        val tokens = given.withLogos(logos)
        val registry = fonts().also { it.register("brand", 600, false, kit.font, "brand") }
        return BrandRender(brandId, meta, tokens, registry, imageSource(meta), kit)
    }

    private fun imageSource(meta: BrandKitMeta) = ImageSource { ref ->
        val asset = assets.get(logoAssetOf(ref, meta) ?: ref) ?: return@ImageSource null
        try {
            images.get(asset.id) { DecodedImageCache.decode(assets.readOriginal(asset)) }
        } catch (e: IOException) {
            null
        }
    }

    /**
     * "logo/<variant>" (the pipeline's default logo reference) names the kit's asset for that variant; anything else is
     * an asset id.
     */
    private fun logoAssetOf(ref: String, meta: BrandKitMeta): String? {
        if (!ref.startsWith("logo/")) return null
        val variant = LogoVariant.entries.firstOrNull { it.name.equals(ref.removePrefix("logo/"), ignoreCase = true) } ?: return null
        return meta.logoAssets[variant] ?: meta.logoAssets[LogoVariant.PRIMARY]
    }
}
