package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * No corner part is drawn under 16 px, and in the wide banner and the strip, which the builder does not fit size by size, no mark is a chip: a mark whose written size at a size
 * is under the class floor is tried at the floor and drawn there where it keeps clear, or left out whole with a sentence.
 */
class CornerFloorTest {
    private val content = migasol.content(migasol.products.first(), "en")
    private val swathSlot = Regex("rider-1-swath-\\d+")
    private val dotsSlot = Regex("rider-2-dots-\\d+")

    private fun frameOf(format: Format) = allFrames.first { it.first.id == format.id }.second

    private fun template(length: Double): Template {
        val swath = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = length).copy(at = 0.0)
        val dots = riderOf(2, RiderShape.DOTS, RiderPlace.CORNER, length = length).copy(at = 0.5, color = "brand:surface")
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(swath, dots))

        return tintedHero(seamTemplate(seam, circleButton = false), "brand:primary")
    }

    private fun built(template: Template, format: Format, lines: MutableList<String>? = null): CreativeDocument =
        assertIs<BuildResult.Built>(
            buildDocumentWith(template, format, content, migasol.tokens, exampleFonts, BuildOptions(cornerTrace = lines)),
            format.id
        ).document

    private fun strokesOf(document: CreativeDocument): List<Layer.Shape> =
        document.layers.filterIsInstance<Layer.Shape>().filter { swathSlot.matches(it.slot.orEmpty()) }

    @Test
    fun `no reach of any class at any built-in size is under 16 px`() {
        for ((format, frame) in allFrames) {
            val shape = aspectClassOf(format)

            for (length in listOf(0.1, 0.5, 1.0)) {
                val reaches = cornerReaches(shape, length, frame)

                assertTrue(reaches.all { it >= DEVICE_SHAPE_MIN_PX - 1e-6 }, "${format.id} at length $length: $reaches")
            }
        }

        assertTrue(cornerReaches(aspectClassOf(allFrames.first().first), 1.0, allFrames.first().second).isNotEmpty(), "positive control: reaches are left")
    }

    @Test
    fun `a build fits no corner part under 16 px in a class it fits, at every built-in size`() {
        val fits = Regex("(stroke|fan) \\w+ fits at ([0-9.]+)")
        var fitted = 0

        for (format in builtInFormats().filter { cornerFitted(aspectClassOf(it)) }) {
            val lines = mutableListOf<String>()

            built(template(1.0), format, lines)

            for (line in lines) {
                val at = fits.find(line)?.groupValues?.get(2)?.toDouble() ?: continue

                fitted++
                assertTrue(at * frameOf(format).u >= DEVICE_SHAPE_MIN_PX - 0.5, "${format.id}: $line is under 16 px")
            }
        }

        assertTrue(fitted > 0, "positive control: some part is fitted")
    }

    @Test
    fun `in the wide banner and the strip a stroke is drawn at its class floor or more, or left out whole and told, never a chip`() {
        var atFloor = 0
        var leftOut = 0

        for (format in builtInFormats().filter { !cornerFitted(aspectClassOf(it)) }) {
            val frame = frameOf(format)
            val floor = max(strokeFloor(aspectClassOf(format)) * frame.u, DEVICE_SHAPE_MIN_PX)
            val document = built(template(0.2), format)
            val strokes = strokesOf(document)

            assertTrue(strokes.all { max(it.width, it.height) >= 0.9 * floor }, "${format.id}: a stroke is under the floor of ${floor.toInt()} px: ${strokes.map { max(it.width, it.height) }}")

            if (strokes.isNotEmpty())
                atFloor++

            if (strokes.size < 2) {
                leftOut++
                assertTrue(
                    document.origin?.deviceNote.orEmpty().contains("leaves out the stroke of the swath at the"),
                    "${format.id}: a stroke left out is told: ${document.origin?.deviceNote}"
                )
            }
        }

        assertTrue(atFloor > 0, "positive control: some wide or strip size draws a stroke at the floor")
        assertTrue(leftOut > 0, "positive control: some wide or strip size leaves a stroke out and says so")
    }

    @Test
    fun `a corner stroke of the wide banner has its longer side at 40 percent of the short side or more, or is left out whole and told, and the fitted classes keep their strokes`() {
        var drawn = 0
        var leftOut = 0
        val stubs = sortedSetOf<String>()

        for (format in builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE })
            for (length in listOf(0.2, 1.0)) {
                val frame = frameOf(format)
                val document = built(template(length), format)
                val strokes = strokesOf(document)

                stubs += strokes.filter { max(it.width, it.height) < 0.4 * frame.u - 1e-6 }.map { "${format.id} at length $length: ${max(it.width, it.height).toInt()} px of ${frame.u.toInt()}" }

                drawn += strokes.size

                if (strokes.size < 2) {
                    leftOut++
                    assertTrue(document.origin?.deviceNote.orEmpty().contains("leaves out the stroke of the swath at the"), "${format.id} at length $length: a stroke left out is told")
                }
            }

        assertEquals(emptySet<String>(), stubs, "the strokes of the wide banner under 40 percent of the short side")
        assertTrue(drawn > 0, "positive control: a wide size draws a stroke at the least reach")
        assertTrue(leftOut > 0, "positive control: a wide size leaves a stroke out and says so")

        for (id in listOf("half-page", "social-portrait"))
            assertEquals(2, strokesOf(built(template(1.0), builtInFormats().first { it.id == id })).size, "$id keeps both strokes of its swath")
    }

    @Test
    fun `a stroke whose written size reaches the floor is drawn as the laws wrote it`() {
        for (format in builtInFormats().filter { !cornerFitted(aspectClassOf(it)) }) {
            val frame = frameOf(format)
            val floor = max(strokeFloor(aspectClassOf(format)) * frame.u, DEVICE_SHAPE_MIN_PX)

            if (cornerExtent(1.0, frame) < floor)
                continue

            val written = strokesOf(built(template(1.0), format))

            assertTrue(written.all { max(it.width, it.height) >= 0.9 * cornerExtent(1.0, frame) }, "${format.id}: the stroke keeps its written size")
        }

        assertEquals(DEVICE_SHAPE_MIN_PX, 16.0)
    }
}
