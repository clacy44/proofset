package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A side of the plate whose padding is under this share of the padding it wants, at an edge of the frame, is a side the clamp cut short (a lopsided plate). */
private const val LOPSIDED_SHARE = 0.5

/** px: how far a plate's edge may stand from the floor and still be at it, and a word nearer the plate than its gap by less than this is at the gap. */
internal const val PLATE_TOLERANCE = 0.5

/** px: how far a size may differ and still be the same size. */
internal const val SAME = 0.01

/** The sentence that says the logo was seated further from the frame's edge so that its plate keeps its padding. */
internal const val PLATE_ROOM_NOTE = "The logo stands further from the frame's edge so that its plate keeps its padding."

/** The sentence that says the words begin further from the logo's plate. */
internal const val PLATE_GAP_NOTE = "The words begin further from the logo's plate."

/** The sentence that says the plate was narrowed to the widest a plate may be. */
internal const val PLATE_WIDTH_NOTE = "The plate is narrowed to the widest a plate may be."

/** The sentence that says the plate was cut back so that it keeps its gap from the product. */
internal const val PLATE_PRODUCT_NOTE = "The plate is kept off the product."

/** The sentence that says the plate was cut back so that the words keep their gap from it. */
internal const val PLATE_WORDS_NOTE = "The plate is cut back so that the words keep their gap from it."

/** The sentence that says the plate was held away from the frame's edges. */
internal const val PLATE_EDGE_NOTE = "The plate is held away from the frame's edges."

/** The box of this layer in artboard pixels. */
internal fun Layer.boxed(): Box = Box(x, y, width, height)

/** Whether [this] is drawn on a frame that has bands of its own (a story): its plate keeps the older rules, and none of the air, the width or the product's gap. */
private fun CreativeDocument.hasBands(): Boolean = artboard.safeArea != defaultSafeArea(artboard.width, artboard.height)

/** The air the plate of [this] keeps from each edge: [plateAirFloor], and the older [plateEdgeFloor] for a frame that has bands of its own. */
private fun CreativeDocument.plateEdge(): Double {
    val short = min(artboard.width, artboard.height).toDouble()

    return if (hasBands()) plateEdgeFloor(short) else plateAirFloor(short)
}

private fun plateAndLogo(document: CreativeDocument): Pair<Box, Box>? {
    val logo = document.layers.firstOrNull { it is Layer.Logo } ?: return null
    val plate = document.layers.firstOrNull { it.slot == "logo-plate" } ?: return null

    return plate.boxed() to logo.boxed()
}

/**
 * Whether the plate of [document] stands at an edge of the frame with its padding on that side under half of the padding it wants: the clamp that holds a plate off
 * the edge ([plateEdgeFloor]) cut it short there, and the logo seated inward could give it back.
 */
internal fun isLopsided(document: CreativeDocument): Boolean {
    val (plate, logo) = plateAndLogo(document) ?: return false
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val edge = document.plateEdge()
    val sides = listOf(
        Triple(plate.x, logo.x - plate.x, plateReach(logo)),
        Triple(plate.y, logo.y - plate.y, platePadY(logo)),
        Triple(width - plate.x - plate.width, plate.x + plate.width - logo.x - logo.width, plateReach(logo)),
        Triple(height - plate.y - plate.height, plate.y + plate.height - logo.y - logo.height, platePadY(logo))
    )

    return sides.any { (away, pad, wanted) -> away <= edge + PLATE_TOLERANCE && pad < LOPSIDED_SHARE * wanted }
}

/** The sides of the plate of [document] whose padding is under the least ([leastPlateReach], [leastPlatePadY]), as the distance from the plate's edge to the frame's edge on each side: none where there is no plate. */
private fun lackingSides(document: CreativeDocument): List<Double> {
    val (plate, logo) = plateAndLogo(document) ?: return emptyList()
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val reach = leastPlateReach(logo)
    val padY = leastPlatePadY(logo)

    return listOf(
        Triple(logo.x - plate.x, reach, plate.x),
        Triple(logo.y - plate.y, padY, plate.y),
        Triple(plate.x + plate.width - logo.x - logo.width, reach, width - plate.x - plate.width),
        Triple(plate.y + plate.height - logo.y - logo.height, padY, height - plate.y - plate.height)
    ).filter { (pad, least, _) -> pad < least - SAME }.map { (_, _, away) -> away }
}

/** Whether the plate of [document] has a side at an edge of the frame with its padding under the least: the logo seated inward by what is missing gives it back. */
internal fun lacksLeastAtEdge(document: CreativeDocument): Boolean = lackingSides(document).any { it <= document.plateEdge() + PLATE_TOLERANCE }

/** Whether the plate of [document] has a side with its padding under the least while a line of words or the button stands at the plate's gap or nearer: the words kept further from the plate give it back. */
internal fun lacksLeastAtWords(document: CreativeDocument): Boolean {
    val (plate, _) = plateAndLogo(document) ?: return false
    val gap = plateWordsGap(min(document.artboard.width, document.artboard.height).toDouble())

    return lackingSides(document).isNotEmpty() && document.layers.filter { it.slot in wordSlots }.any { layer ->
        val box = layer.boxed()
        val dx = max(0.0, max(plate.x - (box.x + box.width), box.x - (plate.x + plate.width)))
        val dy = max(0.0, max(plate.y - (box.y + box.height), box.y - (plate.y + plate.height)))

        hypot(dx, dy) < gap + PLATE_TOLERANCE
    }
}

/** The slots of a document that hold words. */
internal val wordSlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")

/** The box of the logo of [document], or null where it has none. */
internal fun logoBoxOf(document: CreativeDocument): Box? = document.layers.firstOrNull { it is Layer.Logo }?.boxed()

/**
 * Whether the logo of [document] shares an edge with the column of words: its left edge with the left edge of a line of words, or its right edge with the right edge of one,
 * within a pixel. A logo on such an edge is never seated off it for the room of its plate; the plate's padding is cut on that side instead.
 */
internal fun sharesEdgeWithWords(document: CreativeDocument): Boolean {
    val logo = logoBoxOf(document) ?: return false

    return document.layers.filter { it.slot in wordSlots }.map { it.boxed() }.any { word ->
        abs(word.x - logo.x) < SHARED_EDGE || abs(word.x + word.width - (logo.x + logo.width)) < SHARED_EDGE
    }
}

/** px: how far two edges may stand apart and still be one edge. */
private const val SHARED_EDGE = 1.0

/** The gap the words keep from the plate of a design drawn on a frame whose short side is [short]. */
internal fun plateWordsGap(short: Double): Double = max(LOGO_GAP * short, LOGO_WORDS_GAP_FLOOR_PX)

/** Whether a line of words or the button of [document] stands nearer the plate than the words' gap. */
internal fun isNearWords(document: CreativeDocument): Boolean {
    val (plate, _) = plateAndLogo(document) ?: return false
    val gap = plateWordsGap(min(document.artboard.width, document.artboard.height).toDouble())

    return document.layers.filter { it.slot in wordSlots }.any { layer ->
        val box = layer.boxed()
        val dx = max(0.0, max(plate.x - (box.x + box.width), box.x - (plate.x + plate.width)))
        val dy = max(0.0, max(plate.y - (box.y + box.height), box.y - (plate.y + plate.height)))

        hypot(dx, dy) < gap - PLATE_TOLERANCE
    }
}

/**
 * The boxes of the products of [document] as the picture rules read them: the Product layers' and, in a design with one photograph, the located subject of [content] drawn in
 * the hero layer's own crop. A product that nothing locates has no box.
 */
internal fun productBoxes(document: CreativeDocument, content: CreativeContent): List<Box> = productLayers(document, content.heroSubject).map { it.second }

/**
 * Each product of [document] with the layer it stands in and the box it is drawn in: a Product layer with its own box, and the located [subject] of a single photograph in the
 * hero layer's own crop. A product that nothing locates has none. The one reading of where a product stands, for the plate and for the review of the document alone.
 */
internal fun productLayers(document: CreativeDocument, subject: HeroSubject?): List<Pair<Layer, Box>> {
    val cutOuts = document.layers.filter { it is Layer.Image && it.slot == "product" && it.visible }.map { it to it.boxed() }
    val hero = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }
    val drawn = subject?.let { located -> hero?.let { it to subjectBox(located, it.boxed(), it.crop) } }

    return cutOuts + listOfNotNull(drawn)
}

/** The area in square px where [a] and [b] overlap, or 0.0 where they do not. */
internal fun overlapArea(a: Box, b: Box): Double {
    val across = min(a.x + a.width, b.x + b.width) - max(a.x, b.x)
    val down = min(a.y + a.height, b.y + b.height) - max(a.y, b.y)

    return if (across > 0.0 && down > 0.0) across * down else 0.0
}

/**
 * The largest corner radius a plate of [plate] may have and keep the logo's box [logo] inside its rounded shape: at each corner the logo's corner, [a] px in from one side and
 * [b] px from the other, lies inside the quarter circle of radius r when r is at most a + b + the root of 2ab; a plate cut flush to the logo on a side gets no more than that.
 */
internal fun cornerLimit(plate: Box, logo: Box): Double {
    val left = max(0.0, logo.x - plate.x)
    val right = max(0.0, plate.x + plate.width - logo.x - logo.width)
    val top = max(0.0, logo.y - plate.y)
    val bottom = max(0.0, plate.y + plate.height - logo.y - logo.height)

    return listOf(left to top, right to top, left to bottom, right to bottom).minOf { (a, b) -> a + b + sqrt(2 * a * b) }
}

private fun relation(plate: Box, window: Box, tolerance: Double): String {
    val across = min(plate.x + plate.width, window.x + window.width) - max(plate.x, window.x)
    val down = min(plate.y + plate.height, window.y + window.height) - max(plate.y, window.y)

    return when {
        across <= tolerance || down <= tolerance -> "off"
        plate.x >= window.x - tolerance && plate.y >= window.y - tolerance && plate.x + plate.width <= window.x + window.width + tolerance &&
            plate.y + plate.height <= window.y + window.height + tolerance -> "on"
        else -> "across"
    }
}

/**
 * The plate of [document] held off the frame's edges by [plateAirFloor] ([plateEdgeFloor] in a frame with bands of its own), no wider than [plateWidthLimit], and cut back from the words
 * and from each of the product boxes [boxes] toward the logo to the words' gap, never smaller than the logo's own box: the plate only reshaped, no other layer touched. It is applied only where it leaves the plate's place against every picture window as it was (wholly off, wholly on, or across
 * an edge), so that no rule that reads the plate finds anything new; else the plate stands as the build placed it. A document with no plate is returned as it is.
 */
internal fun platesClamped(document: CreativeDocument, boxes: List<Box> = emptyList()): CreativeDocument {
    val bands = document.hasBands()
    val products = if (bands) emptyList() else boxes
    val index = document.layers.indexOfFirst { it is Layer.Shape && it.slot == "logo-plate" }
    val logoLayer = document.layers.firstOrNull { it is Layer.Logo }

    if (index < 0 || logoLayer == null)
        return document

    val plateLayer = document.layers[index] as Layer.Shape
    val plate = plateLayer.boxed()
    val logo = logoLayer.boxed()
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val short = min(width, height)
    val edge = document.plateEdge()
    val gap = plateWordsGap(short)
    var left = min(max(plate.x, edge), logo.x)
    var top = min(max(plate.y, edge), logo.y)
    var right = max(min(plate.x + plate.width, width - edge), logo.x + logo.width)
    var bottom = max(min(plate.y + plate.height, height - edge), logo.y + logo.height)

    val edgeMoved =
        abs(left - plate.x) > SAME ||
        abs(top - plate.y) > SAME ||
        abs(right - (plate.x + plate.width)) > SAME ||
        abs(bottom - (plate.y + plate.height)) > SAME

    val atEdges = listOf(left, top, right, bottom)

    for (layer in document.layers.filter { it.slot in wordSlots }) {
        val word = layer.boxed()
        val beside = word.y < bottom && word.y + word.height > top
        val above = word.x < right && word.x + word.width > left

        if (beside && word.x >= logo.x + logo.width && word.x - gap < right)
            right = max(logo.x + logo.width, min(right, word.x - gap))

        if (beside && word.x + word.width <= logo.x && word.x + word.width + gap > left)
            left = min(logo.x, max(left, word.x + word.width + gap))

        if (above && word.y >= logo.y + logo.height && word.y - gap < bottom)
            bottom = max(logo.y + logo.height, min(bottom, word.y - gap))

        if (above && word.y + word.height <= logo.y && word.y + word.height + gap > top)
            top = min(logo.y, max(top, word.y + word.height + gap))
    }

    val atWords = listOf(left, top, right, bottom)
    val byWords = atWords.zip(atEdges).any { (now, was) -> abs(now - was) > SAME }

    for (product in products) {
        val beside = product.y < bottom && product.y + product.height > top
        val above = product.x < right && product.x + product.width > left

        if (beside && product.x >= logo.x + logo.width && product.x - gap < right)
            right = max(logo.x + logo.width, min(right, product.x - gap))

        if (beside && product.x + product.width <= logo.x && product.x + product.width + gap > left)
            left = min(logo.x, max(left, product.x + product.width + gap))

        if (above && product.y >= logo.y + logo.height && product.y - gap < bottom)
            bottom = max(logo.y + logo.height, min(bottom, product.y - gap))

        if (above && product.y + product.height <= logo.y && product.y + product.height + gap > top)
            top = min(logo.y, max(top, product.y + product.height + gap))
    }

    val byProducts = listOf(left, top, right, bottom).zip(atWords).any { (now, was) -> abs(now - was) > SAME }
    val excess = if (bands) 0.0 else (right - left) - plateWidthLimit(width)
    var narrowedBy = 0.0

    if (excess > 0.0) {
        val roomLeft = logo.x - left
        val roomRight = right - (logo.x + logo.width)
        val fromLeft = min(roomLeft, max(excess / 2, excess - roomRight))
        val fromRight = min(roomRight, excess - fromLeft)
        left += fromLeft
        right -= fromRight
        narrowedBy = fromLeft + fromRight
    }

    val cut = Box(left, top, right - left, bottom - top)
    val tolerance = max(1.0, 0.004 * short)
    val windows = document.layers.filter { it is Layer.Image && it.visible && it.slot in PICTURE_WINDOW_SLOTS }.map { it.boxed() }
    val clamped = if (windows.any { relation(plate, it, tolerance) != relation(cut, it, tolerance) }) plate else cut

    // A pill keeps the round it has, as far as the logo's corners stay inside it: a plate cut flush to the logo on a side gets a small radius.
    val roundest = min(plate.width, plate.height) / 2
    val rounder = min(clamped.width, clamped.height) / 2
    val own = if (plateLayer.cornerRadius >= roundest - SAME) rounder else min(plateLayer.cornerRadius, rounder)
    val radius = min(own, cornerLimit(clamped, logo))
    val drawn = clamped !== plate
    val wordBoxes = document.layers.filter { it.slot in wordSlots }.map { it.boxed() }
    val leastTold = underLeastNotes(clamped, logo, width, height, edge, gap, wordBoxes, products).filter { it !in document.origin?.plateNote.orEmpty() }

    if (abs(clamped.x - plate.x) + abs(clamped.y - plate.y) + abs(clamped.width - plate.width) + abs(clamped.height - plate.height) < SAME &&
        abs(radius - plateLayer.cornerRadius) < SAME &&
        leastTold.isEmpty()
    )
        return document

    val said = document.origin?.plateNote.orEmpty()
    val added = listOfNotNull(
        PLATE_EDGE_NOTE.takeIf { drawn && edgeMoved },
        PLATE_WORDS_NOTE.takeIf { drawn && byWords },
        PLATE_PRODUCT_NOTE.takeIf { drawn && byProducts },
        PLATE_WIDTH_NOTE.takeIf { drawn && narrowedBy > SAME && right - left <= plateWidthLimit(width) + SAME }
    ).filter { it !in said }
    val toldNow = (added + leastTold).distinct()
    val origin = document.origin?.takeIf { toldNow.isNotEmpty() }?.let { it.copy(plateNote = (listOfNotNull(it.plateNote) + toldNow).joinToString(" ")) } ?: document.origin

    return document.copy(
        layers = document.layers.mapIndexed { at, layer ->
            if (at == index) plateLayer.copy(x = clamped.x, y = clamped.y, width = clamped.width, height = clamped.height, cornerRadius = radius) else layer
        },
        origin = origin
    )
}

/**
 * [document], a build of [template] made with [content], as the finishing build draws its plate: for a directed design the plate held off the frame's edges and cut back from the words and from the products of [content]
 * ([platesClamped], [productBoxes]), the plate the user sees before any trial of [finishDecided] seats the logo inward or keeps the words off the plate's padding; for any other design the document as built. The proof and
 * the picture rules judge this document in every measure, so that what they judge is what the finish draws. Where the clamp is skipped against a picture window, [platesClamped] gives the plate as built, here and in the finish alike. The proof reads the words before the polish, as the finish does: a polish that a trial keeps moves the legal line and the subheadline after this plate was drawn. A content with no located product clamps with the cut-out layers only, so the proof reads the plate the finish draws only for a content that carries the product the finish places.
 */
internal fun plateAsDrawn(template: Template, document: CreativeDocument, content: CreativeContent): CreativeDocument =
    if (template.directed) platesClamped(document, productBoxes(document, content)) else document
