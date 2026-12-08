package io.github.clacy44.creative.pipeline.template.product

import kotlinx.serialization.Serializable

/**
 * Names the picture of the product alone (a cut-out with transparency) and where that cut-out stood in the picture it
 * came from (canvas size, top-left corner, size, all in canvas pixels).
 */
@Serializable
data class ProductCut(
    val asset: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)
