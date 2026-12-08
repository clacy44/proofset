package io.github.clacy44.creative.studio.brand.model

import io.github.clacy44.creative.studio.model.BrandInput
import kotlinx.serialization.Serializable

/** POST /api/brands: the new kit's folder name, its brand fields and its kit data. */
@Serializable
data class CreateBrandRequest(
    val id: String,
    val brand: BrandInput,
    val meta: BrandKitMeta
)

/** PUT /api/brands/{id}: the revision the editor started from, and the brand fields and kit data it now holds. */
@Serializable
data class UpdateBrandRequest(
    val baseRevision: Long,
    val brand: BrandInput,
    val meta: BrandKitMeta
)

/** The answer of the palette route: the colors found in a picture, and the [method] that found them. */
@Serializable
data class PaletteSuggestion(
    val colors: List<String>,
    val method: String
)
