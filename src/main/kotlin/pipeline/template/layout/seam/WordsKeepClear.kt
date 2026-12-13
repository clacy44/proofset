package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.textLineBoxes

/**
 * What a corner mark keeps clear of, as set: the box of every laid line of each visible text (from the ascent of its first line to the
 * descent of its last, the boxes the words-ground proof judges the ground under: [textLineBoxes], not measured again), and the whole box of
 * each visible button and logo and the turned box of each badge. A mark may lie inside a text layer's column where no word is set, and
 * never touches a line of words.
 */
internal fun keepClearBoxes(layers: List<Layer>, context: RenderContext): List<Box> = keepClearLabeled(layers, context).map { it.second }

/** [keepClearBoxes] with the name of what each box is: "words", "button", "logo" or "badge". */
internal fun keepClearLabeled(layers: List<Layer>, context: RenderContext): List<Pair<String, Box>> = layers.filter { it.visible }.flatMap { layer ->
    when (layer) {
        is Layer.Text -> textLineBoxes(layer, context).map { "words" to it }
        is Layer.Cta -> listOf("button" to layerBox(layer))
        is Layer.Logo -> listOf("logo" to layerBox(layer))
        is Layer.Badge -> listOf("badge" to turned(layerBox(layer), layer.rotation))
        else -> emptyList()
    }
}
