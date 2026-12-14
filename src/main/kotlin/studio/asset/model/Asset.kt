package io.github.clacy44.creative.studio.asset.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Asset(
    val id: String, // "ast_" + 12 of [a-z0-9]
    val name: String,
    val kind: AssetKind,
    val brandId: String,
    val campaignId: String? = null, // null = reusable across the brand's campaigns
    val productId: String? = null,
    val tags: List<String> = emptyList(),
    val description: String = "",
    val status: AssetStatus = AssetStatus.ACTIVE,
    val file: AssetFile,
    val provenance: Provenance,
    val cutout: CutoutFacts? = null,
    val createdAt: String,
    val updatedAt: String
)

/**
 * The asset's file is a trimmed cut-out; [x], [y] are its top-left corner in the canvas it was cut from; [ground] is
 * "#RRGGBB" of the color removed, or null when the source was already transparent or a service removed its background.
 * [pieces] is how many separate things the cut-out holds (groups of solid pixels that touch nowhere, specks not counted). It is
 * counted only for a cut-out built from a service's outline, and counted again on the file that is stored; for any other cut-out it
 * is 1 and says nothing about the picture, as it is for a record written before the number existed.
 */
@Serializable
data class CutoutFacts(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val x: Int,
    val y: Int,
    val ground: String? = null,
    val pieces: Int = 1
)

@Serializable
data class AssetFile(
    val name: String,
    val mediaType: String,
    val width: Int,
    val height: Int,
    val bytes: Long,
    val sha256: String,
    val hasAlpha: Boolean
)

@Serializable
enum class AssetKind {
    @SerialName("packshot") PACKSHOT,
    @SerialName("cutout") CUTOUT,
    @SerialName("hero") HERO,
    @SerialName("lifestyle") LIFESTYLE,
    @SerialName("background") BACKGROUND,
    @SerialName("logo") LOGO,
    @SerialName("icon") ICON,
    @SerialName("decor") DECOR,
    @SerialName("reference") REFERENCE,
    @SerialName("export") EXPORT,
}

@Serializable
enum class AssetStatus {
    @SerialName("active") ACTIVE,
    @SerialName("candidate") CANDIDATE,
    @SerialName("rejected") REJECTED,
}

@Serializable
enum class AssetOrigin {
    @SerialName("uploaded") UPLOADED,
    @SerialName("generated") GENERATED,
    @SerialName("edited") EDITED,
    @SerialName("derived") DERIVED,
    @SerialName("seeded") SEEDED,
    @SerialName("exported") EXPORTED,
}

@Serializable
data class Provenance(
    val origin: AssetOrigin,
    val derivedFrom: List<String> = emptyList(), // asset ids (reference photo, source of a duplicate)
    val provider: String? = null, // "gemini" | "openai" | "placeholder" | "photoroom"
    val model: String? = null,
    val prompt: String? = null, // the full prompt sent
    val creativePrompt: String? = null, // the editable part of it, so "Regenerate" can start from it
    val shape: String? = null, // "1:1" | "9:16" | "16:9"
    val jobId: String? = null,
    val pipelineKey: String? = null, // "<productId>/generated-1x1-ab12cd34.jpg": the name the pipeline reuses it by
    val placeholder: Boolean = false,
    val durationMs: Long? = null,
    val note: String? = null,
    val createdAt: String
)
