package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.layout.moveInside
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.compiler.box
import io.github.clacy44.creative.pipeline.template.plan.compiler.brand
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.round4
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.sizesOf
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * How many small shapes the mark [panel] of a banner of [shape] is made of before the engine leaves out those that meet
 * the copy; [line] is the width of a line and [angle] the plan's angle in degrees.
 */
internal fun bannerMarkCount(panel: Panel, shape: AspectClass, line: String, angle: Int): Int = bannerParts(panel, shape, line, angle).size

private fun bannerParts(panel: Panel, shape: AspectClass, line: String, angle: Int): List<MarkPart> =
    partsOf(panel.shape, MarkFrame(panel.area, nominalAspect(shape), line, angle)).filter { it.reach.onArtboard() }

/**
 * The small shapes of the mark panel [number] of a banner of [shape]: what [markShapes] starts from, with nothing kept
 * off the words, the button, the badge, the logo or the product, because a banner is not a layout the plan wrote: the
 * engine leaves out each shape that meets them when it builds the banner (LayoutEngine.kt). Slots are
 * "banner-[number]-m1" and on. At most [count] shapes are kept, thinned evenly, so that the banner stays within the
 * layout's cap of shapes.
 */
internal fun bannerMarkShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    line: String,
    angle: Int,
    count: Int = MAX_LAYOUT_SHAPES
): List<ShapeSpec> =
    thinned(bannerParts(panel, shape, line, angle), count).mapIndexed { i, part ->
        ShapeSpec(
            slot = "banner-$number-m${i + 1}",
            name = "Banner panel $number mark ${i + 1}",
            shape = part.kind,
            box = part.box,
            points = part.points,
            fill = FillSpec(color = brand(panel.color)),
            aboveHero = panel.overPicture,
            opacity = round4(panel.opacity / 100.0 * part.opacity)
        )
    }

/**
 * The cells the badge covers in [shape] at every size: its box turned by its tilt and moved into the safe area as the
 * engine sets it (LayoutEngine.kt, badgeLayer), rounded out to whole cells. They are the cells the badge is drawn on,
 * which are not only the cells of its own area: a tilt widens the box and the safe area pushes it in.
 */
internal fun badgeCells(badge: Badge, shape: AspectClass): Area {
    val round = badge.shape == BadgeStyle.CIRCLE || badge.shape == BadgeStyle.BURST
    val spec = box(badge.area, if (round) 1.0 else null)
    val degrees = badge.tilt.toDouble()
    var x0 = GRID
    var x1 = 0
    var y0 = GRID
    var y1 = 0

    for (format in sizesOf(shape)) {
        val frame = frameOf(layoutFormatOf(format))
        val raw = frame.box(spec)
        val turnedRaw = turned(raw, degrees)
        val inside = moveInside(turnedRaw, frame.safe)
        val placed = Box(
            x = raw.x + inside.x - turnedRaw.x,
            y = raw.y + inside.y - turnedRaw.y,
            width = raw.width,
            height = raw.height
        )

        // A circle shows only its inscribed circle; the other shapes fill their box, so the turned box is what they
        // cover.
        val covered = if (badge.shape == BadgeStyle.CIRCLE) placed else turned(placed, degrees)
        x0 = min(x0, floor(covered.x / frame.width * GRID + EDGE).toInt())
        x1 = max(x1, ceil((covered.x + covered.width) / frame.width * GRID - EDGE).toInt())
        y0 = min(y0, floor(covered.y / frame.height * GRID + EDGE).toInt())
        y1 = max(y1, ceil((covered.y + covered.height) / frame.height * GRID - EDGE).toInt())
    }

    return Area(
        x = x0.coerceIn(0, GRID - 1),
        y = y0.coerceIn(0, GRID - 1),
        w = (x1 - x0).coerceIn(1, GRID),
        h = (y1 - y0).coerceIn(1, GRID)
    )
}
