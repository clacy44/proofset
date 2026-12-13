package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout

/** The slot of one line of an echo of a seam's rider. */
private val riderLine = Regex("rider-\\d+-echo-\\d+")

/** What the origin says when a story leaves a rider's lines out. */
private const val RIDER_YIELDS = "The story leaves out the lines of the seam's echo that would lie over the words, the button, the legal line, the logo or the badge: the rider yields, the words stay."

/**
 * In a directed story, takes out each line of an echo of the seam's riders whose outline meets the box of a text, a button, the logo, its plate or the badge: the logo and
 * its plate are seated between the bands where a rider's line may run, and the words never move for a device. What is taken out is decoration, as a device of a banner is ([dropBannerDevices]): it is not
 * recorded in the origin's list of what was left out, which the fit of the words reads, and the origin's [LayoutBuilder.ringNote] says it once. The lines of an echo that lies on a photograph of
 * unknown colors and that the ground's side could not hold are left alone: the device check takes that echo out whole and tells it, so a story never tells one echo twice.
 */
internal fun LayoutBuilder.dropRidersOnStoryCopy() {
    if (!inBands())
        return

    val held = seamEchoes?.unmoved.orEmpty()
    val keepClear = layers
        .filter { it.visible && (it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge || (it is Layer.Shape && it.slot == "logo-plate")) }
        .map { turnedAbout(layerBox(it), it) }
    val gone = layers.filterIsInstance<Layer.Shape>()
        .filter { it.visible && riderLine.matches(it.slot.orEmpty()) && held.none { slot -> it.slot.orEmpty().startsWith("$slot-") } && keepClear.any { box -> meets(it, box) } }
        .map { it.id }
        .toSet()

    if (gone.isEmpty())
        return

    layers.removeAll { it.id in gone }
    ringNote = RIDER_YIELDS
}
