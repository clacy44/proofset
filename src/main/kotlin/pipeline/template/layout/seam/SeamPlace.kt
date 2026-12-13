package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.productBox
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape

/**
 * Sets the seam of [layout] once the words, the logo and the badge are placed. With one photograph whose subject is
 * located (and no product cut) the photograph's crop is first looked for again with the badge's box to keep off, since
 * the badge is placed only now; then the seam yields to the product's box as it is drawn ([seamYield]). The circle
 * button is set on the yielded seam ([discOnSeam], off the product and off what the words draw), then the wedge and the
 * riders that are left are inserted into the layers at index [at], the index right after the picture, so that they are
 * drawn over the picture and under everything else; where the picture is a Backdrop and a Product (a cut-out), [at] is the index of
 * the Product, the seam lies between the two and the product stands over it, and [picturesEnd] is the index right after the Product,
 * where the corner marks go. An outline keeps clear of the box of every text, button, logo and
 * badge. Nothing is done for the seam when the layout has no seam line. The corner marks of the seam's riders need no line and
 * are drawn either way ([placeMarks], which the builder calls once the product is set), after the seam's layers, and so is the wash of a swath
 * ([placeWash]), right after the ground. A Product layer is where the engine first put it; the engine then moves it clear of the button, which is an
 * obstacle to it, and of the seam, which is drawn as planned over a cut-out. Gives back the index the corner marks go at ([placeMarks]).
 */
internal fun LayoutBuilder.placeSeam(layout: ClassLayout, at: Int, picturesEnd: Int = at): Int {
    val before = layers.size

    val planned = seamLines(layout.seam, layout.hero, frame)

    if (planned.isNotEmpty()) {
        val located = content.product == null && content.heroSubject != null

        if (located)
            keepCropOffBadge(layout)

        val riders = drawnRiders(checkNotNull(layout.seam), planned.first(), frame)
        val yielded = seamYield(planned, riders, if (located) productBox() else null, frame)

        discOnSeam(layers, layout.seam, yielded.lines, frame, productBox()) { measureLayer(it, renderContext).bounds }

        val kept = bandsKeptOff(yielded.riders, yielded.lines.first(), frame, badgeAndLogoBoxes(layers), this::meets)
        dropped += kept.leftOut.map { DroppedSlot(it.slot, "the seam's ${it.kind.name.lowercase()} was left out: it would lie over the badge or the logo", DropKind.NO_ROOM) }
        val keepOff = copyBoxesOf(layers) + listOfNotNull(productBox().takeIf { located })
        val framed = if (options.framedOutlines) framedRiders(kept.riders, yielded.lines.first(), frame) else kept.riders
        val drawn = seamLayers(layout.seam, yielded.lines, framed, frame, keepOff)
        val onPhoto = framed.filter { it.kind == RiderShape.ECHO && it.side == RiderPlace.PHOTO }
        seamEchoes = if (onPhoto.isEmpty()) null else SeamEchoes(onPhoto, yielded.lines.first())
        layers.addAll(at, drawn)
        // Every outline the seam plans that is not drawn is noted, whether the builder left it out here or the band's cap or a short span took it out first.
        dropped += checkNotNull(layout.seam).riders
            .filter { it.kind == RiderShape.OUTLINE && drawn.none { layer -> layer.slot.orEmpty().startsWith("${it.slot}-outline") } }
            .map { DroppedSlot(it.slot, "the seam's outline was left out: it has no room clear of the words and the product", DropKind.NO_ROOM) }
    }

    // Under a Product layer the seam lies beneath it, and the corner marks keep their place right after the picture's layers (over the
    // Product); with a single photograph the two indexes are the same and the marks lie right after the picture, under the seam.
    val marksAt = if (at == picturesEnd) at else picturesEnd + (layers.size - before)
    val washed = layers.size

    placeWash(layout)

    return marksAt + (layers.size - washed)
}

/**
 * Draws the corner marks of the seam of [layout] at index [at] (what [placeSeam] gave back), once the product stands where the builder
 * leaves it ([placeProductClear] moves it, and a loud style's may be larger and stand across the seam): the marks are fitted to that box, and
 * not to the one the engine first put the product in, which would take them out afterwards (dropMarksOnProduct).
 */
internal fun LayoutBuilder.placeMarks(layout: ClassLayout, at: Int) =
    placeCornerMarks(layout, at, copyBoxesOf(layers, options.cornersKeepOffPlate), keepClearLabeled(layers, renderContext) + platesOf(layers, options.cornersKeepOffPlate))

/** The box of the plate under the logo among [layers], labeled as the logo it belongs to, when [withPlate]: what the fitted corner marks keep clear of with the logo. */
private fun platesOf(layers: List<Layer>, withPlate: Boolean): List<Pair<String, Box>> =
    if (withPlate) layers.filter { it.visible && it is Layer.Shape && it.slot == PLATE_SLOT }.map { "logo" to layerBox(it) } else emptyList()

/** The slot of the plate under a logo: a corner mark keeps clear of it as it does of the logo. */
private const val PLATE_SLOT = "logo-plate"

/** The boxes of the text, the button, the logo with its plate and the badge among [layers], as built: what an outline and a corner mark keep clear of. */
private fun copyBoxesOf(layers: List<Layer>, withPlate: Boolean = true): List<Box> = layers.mapNotNull { layer ->
    when (layer) {
        is Layer.Text, is Layer.Cta, is Layer.Logo -> turnedAbout(layerBox(layer), layer)
        is Layer.Badge -> turned(layerBox(layer), layer.rotation)
        is Layer.Shape -> if (withPlate && layer.slot == PLATE_SLOT) layerBox(layer) else null
        else -> null
    }
}

/**
 * Draws the single photograph again with the crop [heroCrop] gives now that the badge is placed: the one that keeps the
 * subject off the badge's box grown by the clearance when some candidate does. The first drawing, made before the copy
 * was placed, is read by nothing in between.
 */
private fun LayoutBuilder.keepCropOffBadge(layout: ClassLayout) {
    val spec = layout.hero ?: return
    val index = layers.indexOfFirst { it is Layer.Image && it.slot == "hero" && it.visible }
    val hero = layers.getOrNull(index) as? Layer.Image ?: return
    val crop = heroCrop(spec, layout)

    if (crop != hero.crop)
        layers[index] = hero.copy(crop = crop)
}
