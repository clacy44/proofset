package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.check.document.CheckInput
import io.github.clacy44.creative.pipeline.check.document.copyFindings
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.limitRatio
import io.github.clacy44.creative.pipeline.render.color.missedRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.plan.direct.law.LARGE_DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import java.awt.Color
import java.awt.geom.Rectangle2D
import kotlin.math.roundToInt
import java.awt.geom.Area as OutlineArea

/** The least a band of a wash must show, as a share of the short side across its longer side, to be drawn: a fragment is not paint. */
private const val WASH_LEAST = 0.1

/** Why a wash is left out where copy on it would not keep its contrast at its mix or at half of it, and half of it still reaches the floor. */
private const val WASH_HALVED_WORDS = "The wash is left out: copy on it would have less contrast than the checks ask, even at half its mix."

/** Why a wash is left out where copy on it would not keep its contrast at the least mix at which it is seen, and half of that mix is not seen. */
private const val WASH_COPY_WORDS = "The wash is left out: copy on it would have less contrast than the checks ask at the least mix at which it is seen."

/** The slack that lets the last step of a mix that rises by repeated addition count as reached. */
private const val MIX_TOLERANCE = 1e-9

/** Whether [layer] is a piece of copy: what the contrast check reads and what its background is drawn without. */
private fun isCopy(layer: Layer): Boolean = layer is Layer.Text || layer is Layer.Cta || layer is Layer.Badge

/**
 * The findings of the text contrast check for [candidate], the layers as they stand: the layer and the part of it whose contrast is
 * under what it needs, each found by the check's own functions ([copyFindings]) from the same pixels the check reads, the layers
 * drawn without the copy. The builder draws no photograph (it has none), so a copy that lies on one is measured on what is drawn.
 */
private fun LayoutBuilder.findings(candidate: List<Layer>): Set<String> {
    val insets = Insets(top = 0.0, right = 0.0, bottom = 0.0, left = 0.0)
    val document = CreativeDocument(
        artboard = Artboard(width = format.width, height = format.height, background = null, safeArea = insets),
        layers = candidate,
        origin = null
    )
    val copy = candidate.filter { isCopy(it) && it.visible && it.opacity > 0.0 }
    val background = renderDocument(document, renderContext, 1.0, copy.map { it.id }.toSet())
    val rendered = RenderedDocument(background.image, copy.associate { it.id to measureLayer(it, renderContext) })

    return copyFindings(CheckInput(document, rendered, background, renderContext))
}

/** The contrast, to 1, of [paint] laid over [ground] at [mix] against [ground]. */
private fun washContrast(paint: Color, mix: Double, ground: Color): Double = contrastRatio(mix(paint, mix, ground), ground)

/** [x], a share of the way, as the notes write a percentage. */
private fun percent(x: Double): Int = (x * 100).roundToInt()

/**
 * The mix the wash of [washes] is drawn at: [least], the least mix at which the wash reaches [LARGE_DEVICE_FLOOR] against [ground],
 * or half of it where a piece of copy on it would be found under its contrast by the check at [least] and was not without the wash and
 * the half still reaches the floor; null where neither does. A copy that no band reaches needs no measure. The test is the check's
 * ([findings]), not a second one: the wash is halved or left out exactly when the check would find a fault the wash makes.
 */
private fun LayoutBuilder.washOpacity(
    reach: OutlineArea,
    background: Layer,
    least: Double,
    paint: Color,
    ground: Color,
    washes: (Double) -> List<Layer>
): Double? {
    val touching = layers.filter { isCopy(it) && it.visible }.any { layer ->
        val bounds = measureLayer(layer, renderContext).bounds
        val ink = if (layer is Layer.Text) turnedAbout(bounds, layer) else bounds
        val meets = OutlineArea(Rectangle2D.Double(ink.x, ink.y, ink.width, ink.height))
        meets.intersect(reach)

        !meets.isEmpty
    }

    if (!touching)
        return least

    val before = findings(layers)

    return listOf(least, least / 2).filter { washContrast(paint, it, ground) >= LARGE_DEVICE_FLOOR }.firstOrNull { mix ->
        val drawn = layers.toMutableList().apply { addAll(indexOf(background) + 1, washes(mix)) }

        findings(drawn).all { it in before }
    }
}

/**
 * Draws the wash of the swath of [layout], if it has one: broad ragged bands (washBands) in the swath's color at the opacity
 * [washOpacity] over the ground, right after the background, so that they lie over the ground and under the panels, the
 * photograph, the product, the words, the button, the logo, the badge and the strokes of paint. The diagonal is the one the
 * swath's place chooses (below half the one from the top left, else the one from the top right). The mix starts at [WASH_MIX] and
 * rises in steps of [WASH_MIX_STEP] to at most [WASH_MIX_MAX] until the wash reaches [LARGE_DEVICE_FLOOR] against the ground; a mix
 * above [WASH_MIX] is noted in [LayoutBuilder.washNote]. A band is drawn only where the photograph does not cover it, and the whole
 * wash is left out where the picture covers the frame, where the swath's color is the ground's, where no mix reaches the floor, or where
 * the copy on it would not keep its contrast at the mix or at half of it while the half still reaches the floor: the wash is decoration, so
 * what is left out is not recorded in the origin's list of what was left out; the last two, which are decisions of the contrast, are noted
 * in [LayoutBuilder.washNote]. It is placed once the copy is, since it is measured against it.
 */
internal fun LayoutBuilder.placeWash(layout: ClassLayout) {
    val swath = layout.seam?.riders.orEmpty().firstOrNull { it.kind == RiderShape.SWATH } ?: return
    val count = washBandCount(aspectClassOf(format))
    val background = layers.firstOrNull { it.slot == "background" } as? Layer.Shape ?: return
    val ground = (background.fill as? Fill.Solid)?.color ?: return

    val groundColor = resolveColor(ground, tokens)
    val paint = resolveColor(swath.color, tokens)

    if (count == 0 || groundColor == paint)
        return

    val pictures = layers.filterIsInstance<Layer.Image>().filter { it.visible && it.slot in PICTURE_WINDOW_SLOTS }
    val covered = OutlineArea().apply { pictures.forEach { add(OutlineArea(Rectangle2D.Double(it.x, it.y, it.width, it.height))) } }
    val shown = washBands(count, swath.at < 0.5, frame).map { band ->
        val area = OutlineArea(shapePath(ShapeKind.POLYGON, band.box, 0.0, band.points))
        area.subtract(covered)

        band to area
    }.filter { (_, area) -> !area.isEmpty && maxOf(area.bounds2D.width, area.bounds2D.height) >= WASH_LEAST * frame.u }

    if (shown.isEmpty())
        return

    val all = OutlineArea().apply { shown.forEach { add(it.second) } }
    val washes = { opacity: Double ->
        shown.mapIndexed { i, (band, _) ->
            Layer.Shape(
                id = "wash-${i + 1}",
                name = "Wash ${i + 1}",
                slot = "wash-${i + 1}",
                x = band.box.x,
                y = band.box.y,
                width = band.box.width,
                height = band.box.height,
                opacity = opacity,
                shape = ShapeKind.POLYGON,
                points = band.points,
                fill = Fill.Solid(swath.color)
            )
        }
    }
    val floor = limitRatio(LARGE_DEVICE_FLOOR, 2)
    val least = generateSequence(WASH_MIX) { it + WASH_MIX_STEP }
        .takeWhile { it <= WASH_MIX_MAX + MIX_TOLERANCE }
        .firstOrNull { washContrast(paint, it, groundColor) >= LARGE_DEVICE_FLOOR }

    if (least == null) {
        val best = missedRatio(washContrast(paint, WASH_MIX_MAX, groundColor), LARGE_DEVICE_FLOOR, 2)
        washNote = "The wash is left out: at ${percent(WASH_MIX_MAX)} percent of the swath's color it is $best to 1 against the ground, under the $floor to 1 a wash needs."

        return
    }

    val opacity = washOpacity(all, background, least, paint, groundColor, washes)

    if (opacity == null) {
        val halved = washContrast(paint, least / 2, groundColor) >= LARGE_DEVICE_FLOOR
        washNote = if (halved) WASH_HALVED_WORDS else WASH_COPY_WORDS

        return
    }

    if (opacity > WASH_MIX) {
        val first = missedRatio(washContrast(paint, WASH_MIX, groundColor), LARGE_DEVICE_FLOOR, 2)
        washNote = "The wash is drawn at ${percent(opacity)} percent of the swath's color, not ${percent(WASH_MIX)}: at ${percent(WASH_MIX)} it is $first to 1 against the ground, under the $floor to 1 a wash needs."
    }

    layers.addAll(layers.indexOf(background) + 1, washes(opacity))
}
