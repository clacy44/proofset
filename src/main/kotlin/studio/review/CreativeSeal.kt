package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Why a review or an approval no longer counts. The creative wins when both it and its brand kit changed. */
@Serializable
enum class StaleReason {
    @SerialName("creativeChanged") CREATIVE_CHANGED,
    @SerialName("brandKitChanged") BRAND_KIT_CHANGED,
}

/**
 * Which brand kit, at which seal: the kit's [instance] (see BrandKitMeta.instance) and its seal revision
 * (BrandKitMeta.seal), which moves only when a save changes something drawing or review reads. Revision numbers start
 * at 0 for every kit, so alone they do not say which kit.
 */
data class BrandStamp(
    val instance: String,
    val revision: Long
)

/**
 * What a creative is at this moment: the document's revision, the sha256 of its saved bytes, and the instance and
 * revision of its brand kit.
 */
data class CreativeState(
    val revision: Long,
    val documentHash: String,
    val brand: BrandStamp
)

/**
 * What a review or an approval was made for. A value that is missing was never recorded, and does not match anything.
 */
interface Sealed {
    val revision: Long
    val documentHash: String?
    val brandRevision: Long?
    val brandInstance: String?
}

/**
 * THE rule for whether a review or an approval counts for a creative as it is now: the revision, the document's bytes
 * and the brand kit (its instance and its revision) must all be the ones it was made for. A record stored without the
 * instance counts for nothing. Every reader asks this (the review service, the matrix, the campaign counts and status,
 * the export's selection, record and manifest); nothing compares a revision number by itself.
 */
fun Sealed.staleReason(now: CreativeState): StaleReason? = when {
    revision != now.revision || documentHash != now.documentHash -> StaleReason.CREATIVE_CHANGED
    brandInstance != now.brand.instance || brandRevision != now.brand.revision -> StaleReason.BRAND_KIT_CHANGED
    else -> null
}

/**
 * True when this review or approval counts for [now]; false when it does not, and when there is no creative or no brand
 * kit to count for.
 */
fun Sealed?.countsFor(now: CreativeState?): Boolean = this != null && now != null && staleReason(now) == null

/**
 * The brand kit's instance and seal revision (what a review or an approval is sealed to), or null when there is no such
 * kit.
 */
fun brandStampOf(brands: BrandStore, brandId: String): BrandStamp? =
    brands.readMeta(brandId)?.let { BrandStamp(it.instance, it.seal) }

/** The creative as it is now, or null when it has no saved document or its brand kit is gone. */
fun creativeState(documents: DocumentStore, campaignId: String, key: DocKey, brand: BrandStamp?): CreativeState? {
    val stamp = documents.stamp(campaignId, key) ?: return null
    val brandStamp = brand ?: return null

    return CreativeState(stamp.revision, stamp.sha256, brandStamp)
}
