package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.draw.DecodedImageCache
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.missingBrandKit
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.font.AddedFonts
import io.github.clacy44.creative.studio.font.NoAddedFonts
import io.github.clacy44.creative.studio.review.BrandStamp
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Everything the renderer needs for one brand kit at one revision: its tokens (logo references are asset ids), the
 * bundled fonts, the fonts people added for the studio and for this kit plus the kit's own font as family "brand", and an
 * [ImageSource] over the asset library. Immutable; a new revision is a new one, and so is a change of the added fonts
 * ([generation]).
 */
class BrandRender(
    val brandId: String,
    val meta: BrandKitMeta,
    val tokens: BrandTokens,
    val fonts: FontRegistry,
    val images: ImageSource,
    /** The loaded kit (logo picture, font, colors, legal word lists), for the pipeline run and for review. */
    val kit: BrandKit,
    /** The generation of the added fonts this context was built from. */
    val generation: Long = 0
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
     * True when this context was built from the kit as it is saved now: the same kit (instance), the same save
     * (revision) and the same seal. A seal that moved without a save (a font that was added) shows here, so a context
     * built before it is never taken for the kit as it stands.
     */
    fun isOf(instance: String, revision: Long, seal: Long): Boolean =
        meta.instance == instance && meta.revision == revision && this.seal == seal

    fun context(locale: String): RenderContext = RenderContext(
        tokens = tokens,
        fonts = fonts,
        images = images,
        locale = Locale.forLanguageTag(locale)
    )
}

/**
 * The render context per brand. A brand's context is built once and reused until its kit changes revision or seal;
 * decoded pictures are shared by every brand through one [DecodedImageCache], keyed by asset id (an asset's file never
 * changes). [tokensFor] is the studio's seam for the brand tokens; [fonts] makes a fresh registry of the bundled
 * families, to which the fonts of [addedFonts] are added. A context is also built again when the added fonts have
 * changed since it was built.
 */
class StudioRenderContexts(
    private val brands: BrandStore,
    private val assets: AssetStore,
    private val tokensFor: (kit: BrandKit, revision: Long) -> BrandTokens,
    private val fonts: () -> FontRegistry = ::bundledFonts,
    private val images: DecodedImageCache = DecodedImageCache(),
    private val addedFonts: AddedFonts = NoAddedFonts
) {

    private val cache = ConcurrentHashMap<String, BrandRender>()
    private val loading = ConcurrentHashMap<String, Mutex>()

    private fun cached(brandId: String): BrandRender? {
        val seen = brands.readMeta(brandId) ?: throw missingBrandKit(brandId)

        // A cached context was built from one saved pair (below), so it is as consistent as a fresh one. It is the same
        // kit only when the instance is the same as well: a kit deleted and made again under the same id starts at
        // revision 0 once more. The save (revision) is part of the test, so that a save that only changed words nothing
        // draws still replaces a context whose kit text is old, and so is the seal: it can move with no save (a font
        // was added), and a context holds the seal it was built with, which every picture key, every ETag and every
        // approval decision reads. A change of the added fonts replaces it too.
        return cache[brandId]?.takeIf { it.isOf(seen.instance, seen.revision, seen.seal) && it.generation == addedFonts.generation }
    }

    /**
     * The context for [brandId]; 409 brand_kit_missing when there is no such kit, 422 with the pipeline's own problems
     * when the kit does not load. A cached context is returned at once; a kit that has to be loaded waits for the
     * decode gate as a suspended coroutine, holding no thread, and decodes on the IO dispatcher.
     */
    suspend fun forBrand(brandId: String): BrandRender {
        withContext(Dispatchers.IO) { cached(brandId) }?.let { return it }

        // One load of a brand at a time. Lock order: this brand's mutex, then (briefly, holding no suspension) the
        // store's leaf lock, then the decode gate; nothing holding the leaf lock or the gate asks for the mutex.
        return loading.computeIfAbsent(brandId) { Mutex() }.withLock {
            // The generation of the added fonts is read before anything is built from them: a change that lands while the
            // context is built leaves it with the older number, so the next call builds it again.
            val generation = addedFonts.generation

            // The two files are read again, together, with no save half done: the revision above may belong to a save
            // that has written brand.json and not yet kit.json. Only their bytes are read under the pair lock; the kit
            // is parsed and its logo decoded after it is released, from the text that was read.
            val stored = withContext(Dispatchers.IO) { brands.readPair(brandId) } ?: throw missingBrandKit(brandId)
            cache[brandId]?.takeIf { it.isOf(stored.meta.instance, stored.meta.revision, stored.meta.seal) && it.generation == generation }?.let {
                return@withLock it
            }

            load(brandId, stored, generation).also { cache[brandId] = it }
        }
    }

    /**
     * Makes the brand's context ready (see [forBrand]) without a thread waiting; a kit that is missing or
     * does not load is left for the caller's own call to report.
     */
    suspend fun warm(brandId: String?) {
        if (brandId == null)
            return

        try {
            forBrand(brandId)
        } catch (_: ApiException) {
            // reported by the call that needs the kit
        }
    }

    /** Forgets the brand's context, for a change the revision does not show (a font file replaced in place, say). */
    fun invalidate(brandId: String) {
        cache.remove(brandId)
    }

    private suspend fun load(brandId: String, stored: BrandStore.StoredKit, generation: Long): BrandRender {
        val meta = stored.meta

        val kit = try {
            val brandText = stored.brandText ?: throw InvalidInputException("brand kit", listOf("brand.json is missing"))
            brands.loadKit(brandId, brandText, addedFonts.brandFamilies(brandId))
        } catch (e: InvalidInputException) {
            // A kit read that overlapped the kit's delete finds its files gone: that is the kit being missing, not a
            // kit that does not load.
            if (!brands.exists(brandId))
                throw missingBrandKit(brandId)

            throw invalid("The brand kit ${meta.name} cannot be used to draw.", e.problems)
        }

        val given = tokensFor(kit, meta.seal)

        // The references the renderer asks the image source for are asset ids, so a logo is drawn from the kit's own
        // asset.
        val primary = meta.logoAssets[LogoVariant.PRIMARY]
        val logos = given.logos.mapValues { (variant, ref) -> meta.logoAssets[variant] ?: primary ?: ref }
        val tokens = given.withLogos(logos)
        val registry = fonts().also {
            addedFonts.registerInto(it, brandId)
            it.register(
                family = "brand",
                weight = 600,
                italic = false,
                font = kit.font,
                source = "brand"
            )
        }

        return BrandRender(
            brandId = brandId,
            meta = meta,
            tokens = tokens,
            fonts = registry,
            images = imageSource(meta),
            kit = kit,
            generation = generation
        )
    }

    private fun imageSource(meta: BrandKitMeta) = ImageSource { ref ->
        val asset = assets.get(logoAssetOf(ref, meta) ?: ref) ?: return@ImageSource null

        try {
            images.get(asset.id) { DecodedImageCache.decode(assets.readOriginal(asset)) }
        } catch (_: IOException) {
            null
        }
    }

    /**
     * "logo/<variant>" (the pipeline's default logo reference) names the kit's asset for that variant; anything else is
     * an asset id.
     */
    private fun logoAssetOf(ref: String, meta: BrandKitMeta): String? {
        if (!ref.startsWith("logo/"))
            return null

        val variantName = ref.removePrefix("logo/")
        val variant = LogoVariant.entries.firstOrNull { it.name.equals(variantName, ignoreCase = true) } ?: return null

        return meta.logoAssets[variant] ?: meta.logoAssets[LogoVariant.PRIMARY]
    }
}
