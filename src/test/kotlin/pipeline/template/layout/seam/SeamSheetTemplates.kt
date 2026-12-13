package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec

/**
 * Where the circle button's center is set in the shapes of the diagonal template that are large enough for a disc on the
 * seam (the square, portrait, landscape and tall shapes, whose sizes have a short side of 480 px or more), near the
 * middle of the seam its window gets, as the expressions of the center's x and y; the other shapes keep the family's
 * column button and their seam does not ask for a disc.
 */
private val discCenters = mapOf(
    AspectClass.TALL to ("0.5w" to "0.26h"),
    AspectClass.PORTRAIT to ("0.5w" to "0.42h"),
    AspectClass.SQUARE to ("0.7w" to "0.5h"),
    AspectClass.LANDSCAPE to ("0.557w" to "0.5h")
)

/** The diameter of the circle button of the sheets, as a share of the artboard's short side. */
private const val SHEET_DISC = "0.18u"

/** Half of [SHEET_DISC]. */
private const val SHEET_DISC_HALF = "0.09u"

/** The color role of the sheets' echo: the words' own, the light surface the diagonal's words are set in. */
private const val ECHO_COLOR = "brand:surface"

/** The thickness the sheets' echo is written with: thin (the builder draws an echo's lines at a width of its own). */
private const val ECHO_THICKNESS = "0.004u"

/** The opacity the sheets' echo is written with, 20 percent, the least a rider takes: a pale texture behind the words. */
private const val ECHO_OPACITY = 0.2

/**
 * The seam of the sheets and of the matrix: [shape] with a band on the photograph's side and the circle button set on
 * it, and, when [echo] is true, an echo on the ground side. No outline: no sheet or matrix fixture carries one.
 */
internal fun sheetSeam(shape: SeamKind, echo: Boolean = false): SeamSpec = seamOf(
    shape = shape,
    lean = 24.0,
    bulge = SeamBulgeKind.IN,
    depth = 0.12,
    riders = listOfNotNull(
        riderOf(1, RiderShape.BAND, RiderPlace.PHOTO),
        riderOf(2, RiderShape.ECHO, RiderPlace.GROUND)
            .copy(color = ECHO_COLOR, thickness = ECHO_THICKNESS, opacity = ECHO_OPACITY)
            .takeIf { echo }
    ),
    discOnSeam = true
)

/**
 * [template] with the photograph of every layout tinted in [tint]: the colors it can show lie between the tint's extremes, which the build knows, so that a line or a
 * dot drawn on it can be shown to read or not; an untinted photograph is a ground whose colors the build does not know.
 */
internal fun tintedHero(template: Template, tint: ColorRef): Template = template.copy(
    layouts = template.layouts.mapValues { (_, layout) ->
        layout.copy(hero = layout.hero?.copy(tone = ImageTone(ToneMode.TINTED, tint)))
    }
)

/**
 * The diagonal template with its own decoration taken out, [seam] on every shape's picture, and, when [circleButton] is
 * true and the sheet gives the shape a place, the call-to-action button as a circle of [SHEET_DISC] of its own stack near
 * the seam. The seam asks for a disc only where the sheet gives the button a place.
 */
internal fun seamTemplate(seam: SeamSpec, circleButton: Boolean = true): Template {
    val base = checkNotNull(builtInTemplate("diagonal"))

    return base.copy(
        id = "seam-sheet",
        layouts = base.layouts.mapValues { (shape, layout) ->
            val ctaItem = layout.stacks.flatMap { it.items }.first { it.slot == "cta" }
            val center = discCenters[shape].takeIf { circleButton }

            val stacks = if (center == null) {
                layout.stacks
            } else {
                val (cx, cy) = center
                val button = StackSpec(
                    id = "cta",
                    box = BoxSpec("$cx - $SHEET_DISC_HALF", "$cy - $SHEET_DISC_HALF", SHEET_DISC, SHEET_DISC),
                    align = HAlign.CENTER,
                    valign = VAlign.MIDDLE,
                    items = listOf(ctaItem.copy(cta = ctaItem.cta?.copy(radius = "circle")))
                )
                layout.stacks.map { stack -> stack.copy(items = stack.items.filter { it.slot != "cta" }) } + button
            }

            layout.copy(shapes = emptyList(), stacks = stacks, seam = seam.copy(discOnSeam = seam.discOnSeam && center != null))
        }
    )
}
