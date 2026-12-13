package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.artboardOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.contains
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import java.awt.Shape
import java.awt.geom.Area as ShapeArea
import java.awt.geom.PathIterator
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.abs

/** A rectangle that holds the words must be at least this opaque; below it the ground shows through. */
private const val HOLDER_MIN_OPACITY = 0.8

/** A device whose seen area is smaller than this many square pixels is not seen. */
private const val MIN_VISIBLE_AREA = 1.0

/** A device is seen when this share of its part inside the artboard or more is not hidden by a layer drawn after it. */
internal const val MIN_SEEN_SHARE = 0.10

/** How far under [MIN_SEEN_SHARE] a measure may fall and still count as meeting it: the rounding of flattened outlines. */
private const val AREA_EPSILON = 1e-6

/** The shapes of a flat outline are cut into straight pieces no further than this many pixels from the curve. */
private const val FLATNESS = 0.25

/** The slot of a panel or a banner device: "panel-3", "banner-2", or one circle of an arcs panel, "panel-4-arc2". */
private val deviceSlot = Regex("(panel|banner)-(\\d+)(-arc\\d+)?")

/** The slot of one small shape of a texture mark: "panel-3-m5", "banner-1-m2". */
private val textureSlot = Regex("(panel|banner)-(\\d+)-m\\d+")

/** The slot of the shape the studio draws the whole ground with. */
private const val BACKGROUND_SLOT = "background"

/** The slot of the headline's text layer. */
internal const val HEADLINE_SLOT = "headline"

/** What one thing in a size is, for the kinds term (K). */
internal enum class LayerKind {
    /** A device that covers what lies under it. */
    SOLID,

    /** A device whose opacity is below the cover opacity, so that it shows what lies under it. */
    TRANSLUCENT,

    /** A device that draws a line and no surface: a ring, circles of arcs or an outline. */
    LINE,

    /** The small shapes of one texture mark, together. */
    TEXTURE,

    /** A visible badge. */
    BADGE,

    /** A picture window that is not a plain rectangle. */
    SHAPED_WINDOW
}

/**
 * One device of a built size: a [kind] of device and its seen [area], the part of its outline that lies on the artboard
 * and is not hidden by a layer drawn after it, which is [size] square pixels; its [drawn] area is the whole of that part
 * inside the artboard, hidden or not, which is [drawnSize] square pixels. [shape] is the word of the panel that
 * draws it, null for a shape the family draws. [overPicture] says that some of it is drawn after the picture window. A
 * texture device is all the small shapes of one mark taken together; the circles of one arcs panel are one device.
 */
internal class Device(
    val kind: LayerKind,
    val area: ShapeArea,
    val size: Double,
    val drawn: ShapeArea,
    val drawnSize: Double,
    val shape: PanelShape?,
    val overPicture: Boolean
)

/** The name a device is told apart by, the kind it has and the word of its panel. */
private data class DeviceKey(
    val name: String,
    val kind: LayerKind,
    val shape: PanelShape?
)

/**
 * The devices of the built [document] of a size of class [shape]: the shapes of the
 * plan's panels and of the plan's banner devices, the small shapes of a texture mark taken as one device, and, in a wide
 * or strip banner, the shapes the family draws that are not plain rectangles. The ground and the holder of the words are
 * not devices. The kind of a panel is read from the panel of [plan] that the slot numbers: a line for a word that draws
 * only a line, translucent below [MIN_COVER_OPACITY], else solid. A device counts only by the part of it that is seen:
 * what lies inside the artboard less what a layer drawn after it hides. One whose
 * seen part is under [MIN_SEEN_SHARE] of its part inside the artboard is not a device.
 */
internal fun devicesOf(document: CreativeDocument, plan: LayoutPlan, shape: AspectClass): List<Device> {
    val frame = artboardOf(document).let { ShapeArea(Rectangle2D.Double(it.x, it.y, it.width, it.height)) }
    val holder = wordsHolderOf(document)
    val hiders = hidersOf(document)
    val pictureAt = document.layers.indexOfFirst { it is Layer.Image && it.slot in PICTURE_WINDOW_SLOTS && it.visible }

    return document.layers
        .withIndex()
        .mapNotNull { (index, layer) ->
            val shown = (layer as? Layer.Shape)?.takeIf { it.visible && it.opacity > 0.0 && it !== holder }
            val key = shown?.let { keyOf(it, plan, shape) }

            key?.let { Triple(it, index, layer) }
        }
        .groupBy({ it.first }, { it.second to it.third })
        .mapNotNull { (key, members) ->
            val own = members.map { it.second }
            val inside = ShapeArea()
            val seen = ShapeArea()

            members.forEach { (index, layer) ->
                val within = ShapeArea(outlineOf(layer)).apply { intersect(frame) }
                inside.add(within)
                seen.add(seenPart(within, index, own, hiders))
            }

            val size = areaOf(seen)
            val shown = size >= MIN_VISIBLE_AREA && size >= MIN_SEEN_SHARE * areaOf(inside) - AREA_EPSILON
            val over = pictureAt >= 0 && members.any { it.first > pictureAt }

            if (shown) Device(key.kind, seen, size, inside, areaOf(inside), key.shape, over) else null
        }
}

/** Whether [document] shows a badge. */
internal fun hasBadge(document: CreativeDocument): Boolean = document.layers.any { it is Layer.Badge && it.visible }

/**
 * The holder of the words: the last shape drawn before the headline that is a plain or rounded rectangle with a fill,
 * at least [HOLDER_MIN_OPACITY] opaque, whose box holds the center of the headline's box. Null when the headline is not
 * drawn or no shape holds it.
 */
private fun wordsHolderOf(document: CreativeDocument): Layer.Shape? {
    val headline = document.layers.firstOrNull { it is Layer.Text && it.slot == HEADLINE_SLOT && it.visible } ?: return null
    val center = Point2D.Double(headline.x + headline.width / 2, headline.y + headline.height / 2)

    return document.layers
        .takeWhile { it !== headline }
        .filterIsInstance<Layer.Shape>()
        .lastOrNull {
            it.visible && it.shape == ShapeKind.RECT && it.fill != null && it.opacity >= HOLDER_MIN_OPACITY && boxOf(it).contains(center)
        }
}

/** The device [layer] belongs to, or null when it is not one. */
private fun keyOf(layer: Layer.Shape, plan: LayoutPlan, shape: AspectClass): DeviceKey? {
    val slot = layer.slot.orEmpty()
    val texture = textureSlot.matchEntire(slot)
    val device = deviceSlot.matchEntire(slot)
    val banner = shape == AspectClass.WIDE || shape == AspectClass.STRIP

    return when {
        texture != null -> DeviceKey(deviceNameOf(texture), LayerKind.TEXTURE, panelOf(plan, shape, texture)?.shape)
        device != null -> panelOf(plan, shape, device).let { DeviceKey(deviceNameOf(device), kindOf(it), it?.shape) }
        banner && slot != BACKGROUND_SLOT && layer.shape != ShapeKind.RECT -> DeviceKey(layer.id, LayerKind.SOLID, null)
        else -> null
    }
}

/** "panel-3" or "banner-2": the slot of [match] without the suffix of a mark's small shape or an arcs circle. */
private fun deviceNameOf(match: MatchResult): String = "${match.groupValues[1]}-${match.groupValues[2]}"

/** The panel of [plan] that the slot of [match] numbers (from 1) in a size of class [shape]; null when there is none. */
private fun panelOf(plan: LayoutPlan, shape: AspectClass, match: MatchResult): Panel? {
    val index = match.groupValues[2].toInt() - 1

    val devices = when (shape) {
        AspectClass.WIDE -> plan.banners?.wide
        AspectClass.STRIP -> plan.banners?.strip
        else -> null
    }

    val panels = if (match.groupValues[1] == "banner") devices?.panels else plan.layouts[shape]?.panels

    return panels?.getOrNull(index)
}

/** The kind of a device that [panel] draws; solid when the slot has no panel. */
private fun kindOf(panel: Panel?): LayerKind = when {
    panel == null -> LayerKind.SOLID
    panel.shape.isLine -> LayerKind.LINE
    panel.opacity < MIN_COVER_OPACITY -> LayerKind.TRANSLUCENT
    else -> LayerKind.SOLID
}

/**
 * The area enclosed by [area] in square pixels: its edges cut into straight pieces ([FLATNESS]) and the shoelace sum of them; a
 * hole turns the other way and takes its share off.
 */
internal fun areaOf(area: Shape): Double {
    val c = DoubleArray(6)
    var twice = 0.0
    var startX = 0.0
    var startY = 0.0
    var x = 0.0
    var y = 0.0
    val edges = area.getPathIterator(null, FLATNESS)

    while (!edges.isDone) {
        when (edges.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> {
                twice += x * startY - startX * y
                startX = c[0]
                startY = c[1]
                x = startX
                y = startY
            }
            PathIterator.SEG_LINETO -> {
                twice += x * c[1] - c[0] * y
                x = c[0]
                y = c[1]
            }
            PathIterator.SEG_CLOSE -> {
                twice += x * startY - startX * y
                x = startX
                y = startY
            }
        }

        edges.next()
    }

    twice += x * startY - startX * y

    return abs(twice) / 2
}
