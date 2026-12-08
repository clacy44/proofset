package io.github.clacy44.creative.pipeline.document.style

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class Fill

@Serializable
@SerialName("solid")
data class SolidFill(val color: ColorRef) : Fill()

@Serializable
@SerialName("linear")
data class LinearFill(
    val angle: Double, // degrees: 0 runs left to right, 90 top to bottom
    val stops: List<GradientStop> // 2..8, offsets ascending in 0..1
) : Fill()

@Serializable
data class GradientStop(
    val offset: Double,
    val color: ColorRef,
    val opacity: Double = 1.0
)
