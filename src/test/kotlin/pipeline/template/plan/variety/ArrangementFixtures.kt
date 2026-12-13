package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.defaultSafeArea

/** Where the photograph stands in the frame, as fractions of its width and height. */
internal class Place(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
)

/** The photograph filling the whole frame. */
internal val WHOLE_FRAME = Place(0.0, 0.0, 1.0, 1.0)

/**
 * One hand-made arrangement: the photograph's [place] and mask, the middle of the words ([wordsX], [wordsY], fractions of the frame), the headline's angle,
 * and what does not belong to an arrangement: the [ground] color and the [riders] drawn on it. [panels] lie over the photograph.
 */
internal class Arrangement(
    val place: Place,
    val wordsX: Double,
    val wordsY: Double,
    val headlineAngle: Double = 0.0,
    val ground: String = "#f4efe6",
    val riders: Boolean = false,
    val mask: Mask? = null,
    val panels: List<Layer.Shape> = emptyList()
)

private val face = FontRef("Inter", 800)

/** A panel of [fill] over the whole frame, laid over the photograph, with the layer's own [opacity]. */
internal fun panelOver(
    width: Int,
    height: Int,
    fill: Fill,
    opacity: Double = 1.0,
    slot: String = "panel-1"
) = Layer.Shape(
    id = slot,
    name = slot,
    slot = slot,
    x = 0.0,
    y = 0.0,
    width = width.toDouble(),
    height = height.toDouble(),
    opacity = opacity,
    shape = ShapeKind.RECT,
    fill = fill
)

/** A fade of black from nothing at the left edge to solid at the right edge. */
internal val fadeToTheRight = Fill.Linear(0.0, listOf(GradientStop(0.0, "#000000", 0.0), GradientStop(1.0, "#000000", 1.0)))

/** The mask that keeps the upper right half of a window, cut along its diagonal. */
internal val diagonalMask = Mask(ShapeKind.POLYGON, points = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(1.0, 1.0)))

/**
 * The document of [arrangement] at [width] by [height]: the ground, the photograph, what the arrangement lays over it, a rider, and the words in a column a
 * fifth of the frame wide and three tenths high around the middle it asks for (eyebrow, headline, subheadline, button).
 */
internal fun documentOf(width: Int, height: Int, arrangement: Arrangement): CreativeDocument {
    val w = width.toDouble()
    val h = height.toDouble()
    val place = arrangement.place
    val column = 0.2 * w
    val left = arrangement.wordsX * w - column / 2
    val top = arrangement.wordsY * h - 0.15 * h

    fun text(slot: String, from: Double, tall: Double, angle: Double = 0.0) = Layer.Text(
        id = slot,
        name = slot,
        slot = slot,
        x = left,
        y = top + from * h,
        width = column,
        height = tall * h,
        rotation = angle,
        text = "Words",
        font = face,
        fontSize = 20.0,
        color = "#000000"
    )

    val ground = Layer.Shape(
        id = "background",
        name = "background",
        slot = "background",
        x = 0.0,
        y = 0.0,
        width = w,
        height = h,
        shape = ShapeKind.RECT,
        fill = Fill.Solid(arrangement.ground)
    )
    val photograph = Layer.Image(
        id = "hero",
        name = "hero",
        slot = "hero",
        x = place.left * w,
        y = place.top * h,
        width = (place.right - place.left) * w,
        height = (place.bottom - place.top) * h,
        asset = "hero/proof",
        mask = arrangement.mask
    )
    val rider = Layer.Shape(
        id = "rider-1-band",
        name = "rider-1-band",
        slot = "rider-1-band",
        x = place.left * w,
        y = 0.0,
        width = 0.05 * w,
        height = h,
        shape = ShapeKind.RECT,
        fill = Fill.Solid("#ff6600")
    )
    val button = Layer.Cta(
        id = "cta",
        name = "cta",
        slot = "cta",
        x = left,
        y = top + 0.26 * h,
        width = column,
        height = 0.04 * h,
        text = "Shop",
        font = face,
        fontSize = 14.0,
        textColor = "#ffffff",
        paddingX = 8.0,
        paddingY = 4.0
    )

    return CreativeDocument(
        artboard = Artboard(width = width, height = height, safeArea = defaultSafeArea(width, height)),
        layers = listOf(ground, photograph) + arrangement.panels + listOfNotNull(rider.takeIf { arrangement.riders }) + listOf(
            text("eyebrow", 0.0, 0.04),
            text("headline", 0.05, 0.12, arrangement.headlineAngle),
            text("subheadline", 0.18, 0.05),
            button
        )
    )
}

/** The prints of [arrangement] at every one of the 17 preset sizes, by the size's id. */
internal fun printsOf(arrangement: Arrangement): Map<String, SizePrint> =
    builtInFormats().associate { format: Format -> format.id to sizePrintOf(documentOf(format.width, format.height, arrangement)) }

/** The print of [arrangement] on a frame of 1200 by 600 pixels. */
internal fun printOf(arrangement: Arrangement): SizePrint = sizePrintOf(documentOf(1200, 600, arrangement))
