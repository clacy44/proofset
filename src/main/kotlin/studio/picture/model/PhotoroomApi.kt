package io.github.clacy44.creative.studio.picture.model

import io.github.clacy44.creative.studio.asset.model.Asset
import kotlinx.serialization.Serializable

/** A picture Photoroom cut out: the new [asset], and a [warning] to show beside it when one is due. */
@Serializable
data class PhotoroomCutoutAnswer(
    val asset: Asset,
    val warning: String? = null
)
