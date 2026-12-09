package io.github.clacy44.creative.studio.asset

import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.hero.Hero
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.SLUG
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.studio.asset.image.extensionOf
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.nowIso
import java.io.IOException

private val chosenName = Regex("($SLUG)/(hero|reference)\\.(png|jpg)")
private val generatedName = Regex("($SLUG)/generated-(1x1|9x16|16x9)-[A-Za-z0-9]+\\.(png|jpg)")
private val shapeOfFolder = AspectRatio.entries.associateBy { it.folder }

/**
 * The pipeline's view of the asset library for one campaign (F.4): the Storage that the pipeline's prepareRun reads
 * heroes and reference photos from and writes generated heroes to, so a studio run follows the pipeline's own lookup
 * order exactly (the campaign's chosen hero, then a picture generated earlier for the same prompt, then generation).
 *
 * | the pipeline asks for | the answer |
 * |---|---|
 * | product/hero.png or .jpg | the original of `media[product].heroAssetId`, under the one name that matches its type (a placeholder is not a hero); for a product shown as a product and a backdrop with no such hero, its backdrop |
 * | product/reference.png or .jpg | the same for `media[product].referenceAssetId` |
 * | product/generated-SHAPE-HASH.EXT | the ACTIVE asset of the campaign's brand whose provenance.pipelineKey is that key |
 * | write of a generated name | a new ACTIVE HERO asset, origin GENERATED, with the provider, model and prompt |
 * | anything else | exists is false, read throws IOException, write throws IllegalArgumentException |
 *
 * [promptFor] gives the prompt of a (product id, shape label) pair; the runner fills it from the run's heroStarted
 * events, which come before any lookup.
 */
class AssetLibraryStorage(
    private val store: AssetStore,
    private val campaign: Campaign,
    private val jobId: String,
    private val generator: ImageGenerator,
    private val promptFor: (productId: String, shape: String) -> String?
) : Storage {
    override fun exists(key: String): Boolean = assetFor(key) != null

    override fun read(key: String): ByteArray {
        val asset = assetFor(key) ?: throw IOException("The asset library has nothing under \"$key\".")
        return store.readOriginal(asset)
    }

    override fun write(key: String, bytes: ByteArray) {
        val match = generatedName.matchEntire(key)
            ?: throw IllegalArgumentException(
                "The asset library stores only generated heroes; it cannot write \"$key\"."
            )
        val productId = match.groupValues[1]
        val shape = shapeOfFolder.getValue(match.groupValues[2]).label

        val image = try {
            inspectImage(bytes)
        } catch (e: Exception) {
            serverLog.warn("A picture from {} could not be stored: {}", generator.id, e.toString())
            throw JobFailure(
                "The picture from ${generator.id} cannot be stored: it is not an image the studio can read.",
                e
            )
        }

        // The same rule as the hero stage: a reference photo went to the provider only when the generator can use one.
        val reference = campaign.media[productId]?.referenceAssetId?.takeIf { generator.usesReference }
        val provenance = Provenance(
            origin = AssetOrigin.GENERATED,
            derivedFrom = listOfNotNull(reference),
            provider = generator.id,
            model = generator.model,
            prompt = promptFor(productId, shape),
            shape = shape,
            jobId = jobId,
            pipelineKey = key,
            createdAt = nowIso()
        )
        val draft = AssetDraft(
            name = "${productName(productId)} hero ($shape)",
            kind = AssetKind.HERO,
            brandId = campaign.brandId,
            campaignId = campaign.id,
            productId = productId,
            fileName = key.substringAfter('/')
        )

        store.create(draft, image, provenance)
    }

    override fun locationOf(key: String): String = "the asset library ($key)"

    /**
     * The id of the asset the pipeline's [key] names, or null; the runner turns a hero's storage key into the id a
     * document refers to.
     */
    fun assetIdFor(key: String): String? = assetFor(key)?.id

    /**
     * A placeholder hero is never written through [write] (the pipeline does not save stand-in pictures), but a
     * document has to show something the renderer can find: the picture is kept as an asset flagged placeholder, once
     * for each (product, shape, prompt). The review then reports it as blocking, as it does for any placeholder output.
     */
    fun placeholderAssetId(productId: String, shape: AspectRatio, hero: Hero): String {
        val prompt = promptFor(productId, shape.label)
        val existing = store.all().firstOrNull {
            it.brandId == campaign.brandId && it.provenance.placeholder && it.productId == productId &&
                it.provenance.shape == shape.label && it.provenance.prompt == prompt
        }
        existing?.let { return it.id }

        val image = inspectImage(encodePng(hero.image))
        val provenance = Provenance(
            origin = AssetOrigin.GENERATED,
            provider = generator.id,
            prompt = prompt,
            shape = shape.label,
            jobId = jobId,
            placeholder = true,
            note = "A stand-in picture drawn by the placeholder generator; no provider was called.",
            createdAt = nowIso()
        )
        val draft = AssetDraft(
            name = "${productName(productId)} placeholder hero (${shape.label})",
            kind = AssetKind.HERO,
            brandId = campaign.brandId,
            campaignId = campaign.id,
            productId = productId,
            fileName = "placeholder-${shape.folder}.png"
        )

        return store.create(draft, image, provenance).id
    }

    private fun productName(productId: String) =
        campaign.brief.products.firstOrNull { it.id == productId }?.name ?: productId

    /**
     * The chosen hero when it is a real picture. A product shown as a product and a backdrop needs no photograph, so
     * its backdrop stands in and the run asks the provider for none; a stand-in hero is no hero.
     */
    private fun heroOf(media: ProductMedia): Asset? {
        val chosen = media.heroAssetId
            ?.let(store::get)
            ?.takeIf { !it.provenance.placeholder }

        return chosen ?: store.splitPictures(media)
            ?.backdropId
            ?.let(store::get)
    }

    private fun assetFor(key: String): Asset? {
        chosenName.matchEntire(key)?.let { m ->
            val (productId, role, extension) = m.destructured
            val media = campaign.media[productId] ?: return null
            val asset = (if (role == "hero") heroOf(media) else media.referenceAssetId?.let(store::get)) ?: return null

            return asset.takeIf { extensionOf(it.file.mediaType) == extension }
        }

        if (generatedName.matches(key)) {
            return store.all().firstOrNull {
                it.brandId == campaign.brandId && it.status == AssetStatus.ACTIVE && it.provenance.pipelineKey == key
            }
        }

        return null
    }
}
