package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The seam yields to the product on a single photograph (SeamYield.kt): the bound, the riders, the sliver, the identity. */
class SeamYieldTest {
    private val seams = listOf(SeamKind.DIAGONAL, SeamKind.ARC)

    /** A box of 15 to 60 percent of [window] each way, lying inside it, drawn at random. */
    private fun subjectIn(random: Random, window: Box): Box {
        val width = window.width * random.nextDouble(0.15, 0.60)
        val height = window.height * random.nextDouble(0.15, 0.60)

        return Box(
            x = window.x + random.nextDouble() * (window.width - width),
            y = window.y + random.nextDouble() * (window.height - height),
            width = width,
            height = height
        )
    }

    @Test
    fun `the band depth does not fall as the reach grows, for every seam, window and size`() {
        var checked = 0

        for ((_, frame) in allFrames)
            for ((_, hero) in windows)
                for (shape in seams) {
                    val spec = sheetSeam(shape)
                    val lines = seamLines(spec, hero, frame)

                    for (line in lines) {
                        var last = -1.0

                        for (step in 0..40) {
                            val depth = bandDepth(line.drawnAt(line.planned * step / 40), spec.riders, 0.0, 1.0, frame)

                            assertTrue(depth >= last - 1e-9, "${shape.name} ${line.edge.side} step $step: $depth after $last")
                            last = depth
                            checked++
                        }
                    }
                }

        assertTrue(checked > 1000, "checked $checked")
    }

    @Test
    fun `the drawn reach is the largest that fits the gap, and the planned one when it fits, in every window and size`() {
        val random = Random(20261209)
        var yielded = 0
        var planned = 0
        var straight = 0
        for ((_, frame) in allFrames) for ((_, hero) in windows) for (shape in seams) {
            val spec = sheetSeam(shape)
            val lines = seamLines(spec, hero, frame)

            if (lines.isEmpty())
                continue

            val riders = drawnRiders(spec, lines.first(), frame)
            repeat(8) {
                val subject = subjectIn(random, frame.box(hero.box))
                val result = seamYield(lines, riders, subject, frame)

                for ((i, line) in result.lines.withIndex()) {
                    val info = result.perLine[i]
                    val gap = info.gap ?: continue
                    val span = checkNotNull(facedSpan(subject, line.edge))
                    val left = if (i == 0) result.riders else emptyList()
                    val room = CLEARANCE * frame.u
                    fun need(reach: Double) = bandDepth(lines[i].drawnAt(reach), left, span.start, span.endInclusive, frame) + room

                    assertEquals(lines[i].planned, info.planned, 0.0)

                    if (info.drawn > 0.0)
                        assertTrue(need(info.drawn) <= gap + 1e-9, "${shape.name} ${line.edge.side}: needs ${need(info.drawn)}, gap $gap")

                    if (info.drawn >= minimumReach(line.edge) && info.drawn < info.planned - 1e-9) {
                        assertTrue(need(info.drawn + 2.0) > gap, "${shape.name} ${line.edge.side}: ${info.drawn} px is not the largest")
                        yielded++
                    }

                    if (info.drawn == info.planned)
                        planned++

                    if (info.drawn == 0.0 && info.planned > 0.0)
                        straight++
                }
            }
        }
        assertTrue(yielded > 20, "positive control: lines yielded to a reach between the minimum and the plan's: $yielded")
        assertTrue(planned > 20, "positive control: lines kept their planned reach: $planned")
        assertTrue(straight > 5, "positive control: lines were drawn straight: $straight")
    }

    @Test
    fun `riders are thinned, then left out, before the lean is lost, and none is left that does not fit when the seam is straight`() {
        val (format, frame) = allFrames.first { it.first.id == "social-square" }
        val hero = windows.first { it.first == "photo right" }.second
        val first = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO)
        val second = riderOf(2, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.08u")
        val spec = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(first, second))
        val line = seamLines(spec, hero, frame).single()
        val window = frame.box(hero.box)
        val keep = SEAM_KEEP_LEAN * line.edge.depth
        val room = CLEARANCE * frame.u
        val faceOf = { gap: Double ->
            Box(line.edge.start.x + gap, window.y + window.height * 0.2, window.width * 0.3, window.height * 0.5)
        }
        val span = checkNotNull(facedSpan(faceOf(0.0), line.edge))
        fun gapFor(reach: Double, riders: List<RiderSpec>) =
            bandDepth(line.drawnAt(reach), riders, span.start, span.endInclusive, frame) + room + 0.5

        // A gap that lets the first rider alone keep 12 percent of the depth, but not both riders as written: the second, which
        // reaches the farthest, is drawn thinner (and is not taken out) so that both keep it.
        val lean = seamYield(listOf(line), listOf(first, second), faceOf(gapFor(0.12 * line.edge.depth, listOf(first))), frame)

        assertEquals(emptyList(), lean.perLine.single().dropped.map { it.slot }, "format ${format.id}")
        assertEquals(listOf(second.slot), lean.perLine.single().thinned.map { it.slot })
        assertEquals(listOf(first.slot, second.slot), lean.riders.map { it.slot })
        assertTrue(frame.length(lean.riders.last().thickness) < frame.length(second.thickness), "the second is drawn thinner")
        assertTrue(lean.perLine.single().drawn >= keep, "the lean is kept: ${lean.perLine.single().drawn} of $keep")

        // A gap too small for either rider to keep the lean: both go, the last first.
        val flat = seamYield(listOf(line), listOf(first, second), faceOf(0.5 * frame.length("0.035u") + room), frame)

        assertEquals(listOf(second.slot, first.slot), flat.perLine.single().dropped.map { it.slot })
        assertTrue(flat.riders.isEmpty())
        assertTrue(flat.perLine.single().drawn < keep)
    }

    @Test
    fun `a reach under the minimum is drawn as none, and the line then has no wedge`() {
        val random = Random(7)
        val hero = windows.first { it.first == "photo right" }.second
        var zeroed = 0

        for ((_, frame) in allFrames)
            for (shape in seams) {
                val spec = sheetSeam(shape).copy(riders = emptyList())
                val line = seamLines(spec, hero, frame).single()
                val window = frame.box(hero.box)
                repeat(12) {
                    // A gap of the clearance and a few pixels more: the seam fits a reach of only a few pixels.
                    val gap = CLEARANCE * frame.u + random.nextDouble(0.0, 1.5 * minimumReach(line.edge))
                    val subject = Box(line.edge.start.x + gap, window.y + window.height * 0.3, window.width * 0.3, window.height * 0.3)
                    val result = seamYield(listOf(line), emptyList(), subject, frame)
                    val drawn = result.perLine.single().drawn

                    assertTrue(
                        drawn == 0.0 || drawn >= minimumReach(line.edge) - 1e-9 || drawn == line.planned,
                        "${shape.name}: a drawn reach of $drawn px"
                    )

                    if (drawn == 0.0) {
                        zeroed++
                        assertTrue(seamWedge(result.lines.single(), frame).isEmpty(), "${shape.name}: no wedge for a straight line")
                    }
                }
            }

        assertTrue(zeroed > 5, "positive control: some line was drawn straight: $zeroed")
    }

    @Test
    fun `a subject that meets the edge leaves a straight seam with its ground riders and none that reaches into the photograph`() {
        val (_, frame) = allFrames.first { it.first.id == "social-square" }
        val hero = windows.first { it.first == "photo right" }.second
        val ground = riderOf(2, RiderShape.BAND, RiderPlace.GROUND)
        val spec = seamOf(SeamKind.ARC, depth = 0.12, riders = listOf(riderOf(1, RiderShape.BAND, RiderPlace.PHOTO), ground))
        val line = seamLines(spec, hero, frame).single()
        val window = frame.box(hero.box)
        val touching = Box(window.x - 10.0, window.y + window.height * 0.3, window.width * 0.5, window.height * 0.3)

        val result = seamYield(listOf(line), drawnRiders(spec, line, frame), touching, frame)

        assertEquals(0.0, result.perLine.single().drawn, 0.0)
        assertEquals(listOf(ground.slot), result.riders.map { it.slot })
        assertEquals(1, result.perLine.single().dropped.size)
    }

    @Test
    fun `with no subject, and for a cut-out, every line is drawn as planned with its riders, and the build is the planned seam`() {
        val (format, frame) = allFrames.first { it.first.id == "social-square" }
        val hero = windows.first { it.first == "photo right" }.second
        val spec = sheetSeam(SeamKind.ARC)
        val lines = seamLines(spec, hero, frame)
        val riders = drawnRiders(spec, lines.first(), frame)
        val none = seamYield(lines, riders, null, frame)

        assertSame(lines, none.lines)
        assertSame(riders, none.riders)
        assertTrue(none.perLine.all { it.gap == null && it.drawn == it.planned && it.dropped.isEmpty() })

        var compared = 0
        val builds = listOf(PictureSet.CUTOUT to true, PictureSet.PHOTO to false)

        for (shape in seams)
            for (cellFormat in matrixFormats)
                for ((set, located) in builds) {
                    val cell = SeamCell(set, shape, cellFormat, located = located)
                    val layout = cell.template.layouts.getValue(aspectClassOf(cellFormat.width, cellFormat.height))
                    val planned = seamLayers(layout.seam, layout.hero, frameOf(cell.format))
                    val drawn = cell.document.layers.filterIsInstance<Layer.Shape>().filter { drawnBySeam(it.slot) }

                    assertNull(yieldOf(cell), cell.label)
                    assertEquals(planned, drawn, "${cell.label} draws the planned seam")
                    compared++
                }

        assertNotEquals(0, compared)
        assertEquals(format.id, "social-square")
    }

    @Test
    fun `a subject beside the edge's span leaves the planned reach`() {
        val (_, frame) = allFrames.first { it.first.id == "social-square" }
        val hero = windows.first { it.first == "photo right" }.second
        val spec = sheetSeam(SeamKind.DIAGONAL)
        val line = seamLines(spec, hero, frame).single()
        val window = frame.box(hero.box)
        val beside = Box(window.x + 10.0, window.y + window.height + 40.0, 100.0, 100.0)

        val result = seamYield(listOf(line), drawnRiders(spec, line, frame), beside, frame)

        assertNull(facedSpan(beside, line.edge))
        assertNull(result.perLine.single().gap)
        assertEquals(line.planned, result.perLine.single().drawn, 0.0)
        assertSame(line, result.lines.single())
    }
}
