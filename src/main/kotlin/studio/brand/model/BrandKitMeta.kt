package io.github.clacy44.creative.studio.brand.model

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import kotlinx.serialization.Serializable

/**
 * The part of a brand kit that brand.json does not hold. Prohibited messaging lives in brand.json (prohibitedWords,
 * prohibitedWordsByLocale), where the pipeline reads it.
 */
@Serializable
data class BrandKitMeta(
    val id: String,
    val name: String,
    val revision: Long = 0,
    /**
     * Which kit this is: a random value given when the kit is created and never reused, so that a kit deleted and
     * created again under the same id is another kit, whatever its revision number. Reviews and approvals are sealed to
     * it beside [revision]. The server sets it; a value sent by a client is ignored. A kit file found without one is
     * given one, once, when the workspace is opened (see BrandStore.openAll); a read never writes.
     */
    val instance: String = "",
    val logoAssets: Map<LogoVariant, String>, // asset ids; PRIMARY required
    val voice: String = "",
    val tone: String = "",
    val guidelines: String = "",
    val approvedMessaging: List<String> = emptyList(),
    val packagingReferences: List<String> = emptyList(), // asset ids
    val referenceImagery: List<String> = emptyList(), // asset ids
    val createdAt: String,
    val updatedAt: String,
    /**
     * What reviews and approvals are sealed to: moves (+1) only on a save that changes something drawing, layout or
     * review reads, while [revision] moves on every save that writes. The server sets it; a value sent by a client is
     * ignored. Absent only in a kit file written before it existed and not yet opened by the server (see
     * BrandStore.openAll): read it through [seal], which then says [revision].
     */
    val sealRevision: Long? = null
)

/**
 * The revision reviews and approvals are sealed to: [BrandKitMeta.sealRevision], or [BrandKitMeta.revision] for a kit
 * written before there was one. The only reader of it.
 */
val BrandKitMeta.seal: Long get() = sealRevision ?: revision
