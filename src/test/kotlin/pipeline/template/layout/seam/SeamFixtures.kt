package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamEnd
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec

/** The frame every layout is computed on at each of the 17 built-in formats (the story's is its virtual one). */
internal val allFrames: List<Pair<Format, Frame>> = builtInFormats().map { it to frameOf(layoutFormatOf(it)) }

/** A hero window of the given box, in length expressions. */
internal fun windowOf(x: String, y: String, w: String, h: String) = HeroSpec(BoxSpec(x, y, w, h))

/** The windows the seam tests run on: one inner edge on each side, and two facing edges. */
internal val windows: List<Pair<String, HeroSpec>> = listOf(
    "photo right" to windowOf("0.45w", "0h", "0.55w", "1h"),
    "photo left" to windowOf("0w", "0h", "0.55w", "1h"),
    "photo top" to windowOf("0w", "0h", "1w", "0.55h"),
    "photo bottom" to windowOf("0w", "0.45h", "1w", "0.55h"),
    "photo middle" to windowOf("0.3w", "0h", "0.4w", "1h")
)

/** A seam on the primary ground; the riders and the lean are the caller's. */
internal fun seamOf(
    shape: SeamKind,
    lean: Double = 0.0,
    rise: SeamEnd = SeamEnd.START,
    bulge: SeamBulgeKind = SeamBulgeKind.IN,
    depth: Double = 0.0,
    riders: List<RiderSpec> = emptyList(),
    discOnSeam: Boolean = false
) = SeamSpec(shape, lean, rise, bulge, depth, "brand:primary", riders, discOnSeam)

/** A rider of the given kind and side, centered on the seam's middle and spanning all of it. */
internal fun riderOf(
    number: Int,
    kind: RiderShape,
    side: RiderPlace,
    thickness: String = "0.035u",
    at: Double = 0.5,
    length: Double = 1.0
) = RiderSpec("rider-$number", kind, side, at, length, thickness, "brand:accent", 1.0)

/** The sides a kind of rider may take (the plan's table of riders). */
internal val ridersSides: Map<RiderShape, List<RiderPlace>> = mapOf(
    RiderShape.BAND to listOf(RiderPlace.PHOTO, RiderPlace.GROUND),
    RiderShape.GHOST to listOf(RiderPlace.PHOTO, RiderPlace.GROUND),
    RiderShape.OUTLINE to listOf(RiderPlace.ACROSS),
    RiderShape.ECHO to listOf(RiderPlace.GROUND, RiderPlace.PHOTO),
    RiderShape.SWATH to listOf(RiderPlace.ACROSS, RiderPlace.PHOTO),
    RiderShape.DOTS to listOf(RiderPlace.GROUND, RiderPlace.PHOTO)
)

/** Whether the layer with this slot is one the seam draws: its wedge or a rider. */
internal fun drawnBySeam(slot: String?): Boolean = slot != null && (slot.startsWith("seam-wedge-") || slot.startsWith("rider-"))

/** The center of the circle through three points that are not in a line. */
internal fun circumcenter(a: Vec, b: Vec, c: Vec): Pair<Double, Double> {
    val d = 2 * (a.x * (b.y - c.y) + b.x * (c.y - a.y) + c.x * (a.y - b.y))
    val sa = a.x * a.x + a.y * a.y
    val sb = b.x * b.x + b.y * b.y
    val sc = c.x * c.x + c.y * c.y
    val cx = (sa * (b.y - c.y) + sb * (c.y - a.y) + sc * (a.y - b.y)) / d
    val cy = (sa * (c.x - b.x) + sb * (a.x - c.x) + sc * (b.x - a.x)) / d

    return cx to cy
}
