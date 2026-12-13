package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A fan of dots is drawn on a ground the build knows, where it reaches [DEVICE_FLOOR], and whole: where the corner it asked for lies on a photograph of unknown colors the fan is tried
 * at the other corners, and where none holds it, it is left out with a sentence; where the product takes a dot, it takes the fan.
 */
class DotsOnGroundTest {
    private val dotsSlot = Regex("rider-2-dots-\\d+")
    private val photograph = migasol.content(migasol.products.first(), "en")
    private val cutout = splitExamples.first().content("en")

    /** The dots of a whole fan. */
    private val wholeFan = dotsFanAt(FrameCorner.TOP_LEFT, 100.0, allFrames.first().second).size

    private val movedTo = Regex("draws the dots at the (.+?) corner: at the")

    private fun template(at: Double, color: String = "brand:surface"): Template {
        val dots = riderOf(2, RiderShape.DOTS, RiderPlace.CORNER, length = 1.0).copy(at = at, color = color)

        return seamTemplate(seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(dots)), circleButton = false)
    }

    private fun built(template: Template, content: CreativeContent, format: Format, lines: MutableList<String>? = null): CreativeDocument =
        assertIs<BuildResult.Built>(
            buildDocumentWith(template, format, content, migasol.tokens, exampleFonts, BuildOptions(cornerTrace = lines)),
            format.id
        ).document

    private fun dotsOf(document: CreativeDocument): List<Pair<Int, Layer.Shape>> =
        document.layers.withIndex().filter { dotsSlot.matches(it.value.slot.orEmpty()) }.map { it.index to (it.value as Layer.Shape) }

    /** The least contrast of the dots of [document] against what lies under each, or null where a dot lies on a photograph whose colors are not known or on nothing. */
    private fun leastContrast(document: CreativeDocument): Double? {
        val ground = GroundColors(document.copy(origin = null), migasol.tokens)
        val first = dotsOf(document).first().first

        return dotsOf(document).minOf { (_, dot) ->
            val under = ground.under(first, Box(dot.x, dot.y, dot.width, dot.height))

            if (under.photograph || under.colors.isEmpty())
                return null

            val paint = resolveColor(assertIs<Fill.Solid>(dot.fill).color, migasol.tokens)

            under.colors.minOf { contrastRatio(mix(paint, dot.opacity * paint.alpha / 255.0, it.color), it.color) }
        }
    }

    @Test
    fun `every dot of a fan drawn over an untinted photograph lies on a known ground and reaches the floor, or the fan is not drawn and the build says why`() {
        var drawn = 0
        var moved = 0
        var out = 0

        for (at in listOf(0.0, 0.3, 0.5, 0.8))
            for (format in builtInFormats()) {
                val document = built(template(at), photograph, format)

                if (dotsOf(document).isEmpty()) {
                    assertTrue(document.origin?.deviceNote.orEmpty().contains("leaves out the dots"), "${format.id} at $at: a fan that is not drawn is told")
                    out++

                    continue
                }

                drawn++
                assertEquals(wholeFan, dotsOf(document).size, "${format.id} at $at: a fan that is drawn is whole")
                val ratio = leastContrast(document)

                assertTrue(ratio != null && ratio >= DEVICE_FLOOR, "${format.id} at $at: the dots read at $ratio")

                if (document.origin?.deviceNote.orEmpty().contains("draws the dots at the"))
                    moved++
            }

        assertTrue(drawn > 0, "positive control: some size draws its dots")
        assertTrue(moved > 0, "positive control: some size draws its dots at another corner than the one asked for")
        assertTrue(out > 0, "positive control: some size leaves its dots out and says so")
    }

    @Test
    fun `a fan of the seam's dots that loses a dot to the product loses all its dots, and the build says so`() {
        var taken = 0
        val dots = riderOf(2, RiderShape.DOTS, RiderPlace.PHOTO, thickness = "0.035u", length = 0.5).copy(color = "brand:surface")
        val seam = seamOf(SeamKind.ARC, lean = 24.0, depth = 0.12, bulge = SeamBulgeKind.IN, riders = listOf(dots))

        for (set in PictureSet.entries)
            for (format in builtInFormats()) {
                val lines = mutableListOf<String>()
                val document = built(tintedHero(seamTemplate(seam, circleButton = false), "brand:ink"), cellContent(set), format, lines)
                val hit = lines.any { Regex("rider-2-dots-\\d+ taken out by the product").containsMatchIn(it) }

                if (!hit)
                    continue

                taken++
                assertEquals(emptyList(), dotsOf(document), "${format.id}: the product took a dot, so no dot of the rider is left")
                assertTrue(document.origin?.deviceNote.orEmpty().contains("the product would take some of them"), "${format.id}: the build says so")
            }

        assertTrue(taken > 0, "positive control: the product takes a dot of some fan")
    }

    @Test
    fun `where the fit left no room for the fan at its asked corner, the other corners are tried, and a fan is drawn at one where it holds`() {
        var empty = 0
        var rescued = 0

        for (content in listOf(photograph, cutout))
            for (at in listOf(0.0, 0.3, 0.5, 0.8))
                for (format in builtInFormats()) {
                    val lines = mutableListOf<String>()
                    val document = built(template(at), content, format, lines)

                    if (lines.none { "the fit left no dots there" in it })
                        continue

                    empty++

                    if (dotsOf(document).isNotEmpty()) {
                        rescued++
                        assertTrue(document.origin?.deviceNote.orEmpty().contains("draws the dots at the"), "${format.id} at $at: the move is told")
                    }
                }

        assertTrue(empty > 0, "positive control: the fit leaves some fan without room at its corner")
        assertTrue(rescued > 0, "some such fan is drawn at another corner")
    }

    @Test
    fun `a fan is fitted whole or not at all, never with the dots that meet something left out`() {
        val square = allFrames.first { it.first.id == "social-square" }.second
        val dots = riderOf(2, RiderShape.DOTS, RiderPlace.CORNER, length = 1.0).copy(at = 0.0)
        val nominal = cornerReaches(AspectClass.SQUARE, 1.0, square).first()
        val outerDot = dotsFanAt(FrameCorner.TOP_LEFT, nominal, square).last().box
        val inCorner = Box(0.0, 0.0, 0.02 * square.u, 0.02 * square.u)
        val clear = fittedParts(dots, square, AspectClass.SQUARE, emptyList(), null)

        assertEquals(wholeFan, clear.size, "positive control: a fan with nothing in its way is whole")

        for (avoided in listOf(listOf(inCorner), listOf(outerDot), listOf(inCorner, outerDot)))
            assertTrue(fittedParts(dots, square, AspectClass.SQUARE, avoided, null).size in listOf(0, wholeFan), "a box of $avoided leaves the fan whole or not drawn")

        assertEquals(emptyList(), fittedParts(dots, square, AspectClass.SQUARE, listOf(inCorner), null), "a box on the dot in the corner leaves the fan no reach")
    }

    @Test
    fun `a fan on a flat ground or a tinted photograph is whole at every size or left out and told, and a wide banner or a strip moves it before the product takes it`() {
        var drawnWide = 0

        for (content in listOf(photograph, cutout))
            for (at in listOf(0.0, 0.3, 0.5, 0.8))
                for (format in builtInFormats()) {
                    val lines = mutableListOf<String>()
                    val document = built(tintedHero(template(at), "brand:primary"), content, format, lines)
                    val count = dotsOf(document).size

                    if (count == 0)
                        assertTrue(document.origin?.deviceNote.orEmpty().contains("leaves out the dots"), "${format.id} at $at: no dots, and the build says why")
                    else
                        assertEquals(wholeFan, count, "${format.id} at $at: a fan that is drawn is whole")

                    assertTrue(lines.none { Regex("rider-2-dots-\\d+ taken out by the product").containsMatchIn(it) }, "${format.id} at $at: the fan is placed clear of the product, not taken off it afterwards")

                    if (count > 0 && !cornerFitted(aspectClassOf(format)))
                        drawnWide++
                }

        assertTrue(drawnWide > 0, "positive control: a wide banner or a strip draws a fan")
    }

    @Test
    fun `a fan moved to another corner never lands in a corner that a swath of the seam takes`() {
        var moved = 0

        for (content in listOf(photograph, cutout))
            for (dotsAt in listOf(0.3, 0.55, 0.8))
                for (format in builtInFormats()) {
                    val swath = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = 1.0).copy(at = 0.0)
                    val dots = riderOf(2, RiderShape.DOTS, RiderPlace.CORNER, length = 1.0).copy(at = dotsAt, color = "brand:surface")
                    val template = seamTemplate(seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(dots, swath)), circleButton = false)
                    val sentence = movedTo.find(built(template, content, format).origin?.deviceNote.orEmpty()) ?: continue
                    val corner = FrameCorner.entries.first { it.words == sentence.groupValues[1] }

                    moved++
                    assertTrue(corner !in listOf(FrameCorner.TOP_LEFT, FrameCorner.BOTTOM_RIGHT), "${format.id} dots at $dotsAt: the fan moved to ${corner.words}, where the swath draws its stroke")
                }

        assertTrue(moved > 0, "positive control: a fan moves at $moved sizes")
    }
}
