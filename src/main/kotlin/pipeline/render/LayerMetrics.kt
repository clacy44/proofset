package io.github.clacy44.creative.pipeline.render

import kotlinx.serialization.Serializable

@Serializable
data class Box(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double
)

/**
 * What the renderer measured for one layer. Serialized: the browser receives it to place selection handles and the text
 * caret.
 */
@Serializable
data class LayerMetrics(
    val id: String,
    val bounds: Box, // what is actually drawn, unrotated, artboard px; may exceed the layer box
    val sprite: Box, // region the sprite image covers: bounds union box, rounded out to whole pixels
    val text: TextMetrics? = null // text, cta and badge layers
)

@Serializable
data class TextMetrics(
    val fontSize: Double, // the size used (after fit)
    val lines: Int,
    val contentHeight: Double,
    val baselines: List<Double>, // artboard y of each baseline
    val lineWidths: List<Double>,
    val overflow: Boolean, // more lines than allowed, or taller than the box
    val missingGlyphs: Boolean, // the font cannot draw some character (Font.canDisplayUpTo != -1)
    val fontFallback: Boolean, // the requested family was not registered; Inter was used
    val plateLeftOut: Int = 0, // the plated pieces of an accent that the plate's clamp left without a plate (render/draw/AccentPlates.kt)
    val accentFaceLast: Boolean = false // the last line holds a word set in a face of its own, whose ink may reach past the line's box
)
