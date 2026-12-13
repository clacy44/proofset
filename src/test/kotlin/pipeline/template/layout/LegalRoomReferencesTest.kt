package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.wordsCases
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import java.awt.geom.Area
import java.awt.geom.PathIterator
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** px squared: how much more of a product a rider's outline may cover, once a legal line appears, before it counts as covering more. */
private const val COVER_SLACK = 0.5

/** px: how flat a curve is taken to be when the area of a shape is summed. */
private const val FLATNESS = 0.05

/**
 * What a legal line that now fits (the column's own room, [BuildOptions.legalRoom]) moves in the reference designs at the two rectangles. The words, the button, the logo and every layer that
 * is not a rider stand where they stood without the line. A rider's outline keeps the build's clearance from every laid line of words, the legal line included, and a rider that took another seat
 * because the line appeared covers no more of a product, measured on its outline against the product's box.
 */
@Tag("slow")
class LegalRoomReferencesTest {
    private val cases = wordsCases().filter { !it.cutout && it.reference.file in setOf("ref-3-flash", "ref-4-curve") }
    private val sizes = setOf("medium-rectangle", "large-rectangle")

    private fun CreativeDocument.riders(): List<Layer> = layers.filter { it.id.startsWith("rider-") }

    private fun reach(box: Box, margin: Double): Rectangle2D = Rectangle2D.Double(box.x - margin, box.y - margin, box.width + 2 * margin, box.height + 2 * margin)

    /** The part of what [rider] draws (its outline, not the box of its layer, which a diagonal stroke leaves mostly empty) that lies within [margin] of [box]. */
    private fun shared(rider: Layer, box: Box, margin: Double = 0.0): Area {
        val common = Area(outlineOf(rider))
        common.intersect(Area(reach(box, margin)))

        return common
    }

    /** px squared: the area of [area], summed over its flattened outline. */
    private fun areaOf(area: Area): Double {
        val path = area.getPathIterator(null, FLATNESS)
        val corners = DoubleArray(6)
        var sum = 0.0
        var startX = 0.0
        var startY = 0.0
        var lastX = 0.0
        var lastY = 0.0

        while (!path.isDone) {
            when (path.currentSegment(corners)) {
                PathIterator.SEG_MOVETO -> {
                    startX = corners[0]
                    startY = corners[1]
                    lastX = startX
                    lastY = startY
                }

                PathIterator.SEG_LINETO -> {
                    sum += lastX * corners[1] - corners[0] * lastY
                    lastX = corners[0]
                    lastY = corners[1]
                }

                PathIterator.SEG_CLOSE -> {
                    sum += lastX * startY - startX * lastY
                    lastX = startX
                    lastY = startY
                }
            }

            path.next()
        }

        return abs(sum) / 2
    }

    private fun cover(rider: Layer, boxes: List<Box>): Double = boxes.sumOf { areaOf(shared(rider, it)) }

    @Test
    fun `a legal line that appears at a rectangle moves no layer but the riders, and every rider keeps its clearance of every line of words and covers no more of a product than it did`() {
        var gained = 0
        var moved = 0
        val leftOut = mutableListOf<String>()
        val crowded = mutableListOf<String>()
        val covering = mutableListOf<String>()

        for (case in cases) {
            val content = case.copy.getValue("en")
            val template = fitPlan(fitLawWords(case.given, case.meter()).accepted, case.formats, content, case.brand.tokens, exampleFonts, case.pictures).accepted.template

            for (format in case.formats.filter { it.id in sizes }) {
                val without = (buildDocumentWith(template, format, content, case.brand.tokens, exampleFonts, BuildOptions().withoutLegalRoom()) as? BuildResult.Built)?.document ?: continue
                val with = (buildDocumentWith(template, format, content, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built)?.document ?: continue

                if (without.layers.none { it.slot == "legal" } && with.layers.any { it.slot == "legal" })
                    gained++
                else
                    continue

                val where = "${case.name} ${format.id}"
                val fixed = { document: CreativeDocument -> document.layers.filter { it.slot != "legal" && !it.id.startsWith("rider-") }.map { it.id to it.boxed() } }
                assertEquals(fixed(without), fixed(with), "$where: every layer but the legal line and the riders is where it was")

                val lines = wordLineBoxes(with, case.brand.tokens, exampleFonts)
                val legalLines = wordLineBoxes(with.copy(layers = with.layers.filter { it.slot == "legal" }), case.brand.tokens, exampleFonts)
                val room = CLEARANCE * min(with.artboard.width, with.artboard.height)
                leftOut += without.riders().filter { was -> with.riders().none { it.id == was.id } }.map { "$where: ${it.id}" }

                for (rider in with.riders()) {
                    val near = lines.filter { shared(rider, it, room).isEmpty.not() }

                    if (near.isNotEmpty())
                        crowded += "$where: ${rider.id} at ${rider.boxed()} lies within ${room} px of ${near}; the legal text's laid lines are $legalLines"

                    val was = without.riders().firstOrNull { it.id == rider.id } ?: continue

                    if (was.boxed() == rider.boxed())
                        continue

                    moved++
                    val before = cover(was, productBoxes(without, content))
                    val after = cover(rider, productBoxes(with, content))

                    if (after > before + COVER_SLACK)
                        covering += "$where: ${rider.id} covers $after px squared of a product at ${rider.boxed()}, $before at ${was.boxed()} before; the products stand at ${productBoxes(with, content)}"
                }
            }
        }

        println("LEGAL-ROOM-REFERENCES sizes that gain the line=$gained riders moved=$moved riders left out=$leftOut")
        println("LEGAL-ROOM-REFERENCES within the clearance of a line of words: $crowded")
        println("LEGAL-ROOM-REFERENCES covering a product more: $covering")
        assertTrue(gained > 0, "positive control: a legal line appears at $gained sizes of the references")
        assertTrue(crowded.isEmpty(), "riders within the clearance of a line of words: $crowded")
        assertTrue(covering.isEmpty(), "riders that cover more of a product after they moved: $covering")
    }
}
