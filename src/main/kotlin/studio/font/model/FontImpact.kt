package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.Serializable

/** What an added font does to one brand kit: [creatives] of its creatives (one or more) are drawn with another face now. */
@Serializable
class FontImpact(
    val brandId: String,
    val name: String,
    val creatives: Int
)
