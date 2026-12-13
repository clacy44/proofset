package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.check.document.turnedBounds
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.layout.seam.keepClearBoxes
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.textLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val SLACK = 1e-6

/** One eighth of a line: the most that a piece of a turned line may stand taller than the line. */
private const val EIGHTH = 0.125

private val display = FontRef("brand:display", 700)

private val format = Format(
    id = "turned-test",
    name = "Turned test",
    group = FormatGroup.CUSTOM,
    width = 1000,
    height = 600
)

private val context = RenderContext(migasol.tokens, exampleFonts, { null }, Locale.ROOT)

private fun text(
    slot: String,
    words: String,
    y: Double,
    rotation: Double = 0.0,
    color: String = "#000000",
    height: Double = 300.0
) = Layer.Text(
    id = slot,
    name = slot,
    slot = slot,
    x = 100.0,
    y = y,
    width = 800.0,
    height = height,
    rotation = rotation,
    text = words,
    font = display,
    fontSize = 80.0,
    align = HAlign.LEFT,
    color = color
)

private fun headline(rotation: Double) = text("headline", "Make mornings golden today", 100.0, rotation)

private fun documentOf(vararg layers: Layer) = CreativeDocument(
    artboard = Artboard(width = 1000, height = 600, background = "#FFFFFF", safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
    layers = layers.toList()
)

private fun Box.corners() = listOf(x to y, x + width to y, x to y + height, x + width to y + height)

private fun Box.holds(x: Double, y: Double) = x >= this.x - SLACK && x <= this.x + width + SLACK && y >= this.y - SLACK && y <= this.y + height + SLACK

/** The corner of [box] as the renderer turns it: [AffineTransform] about the center of [layer]'s box, clockwise for a positive angle. */
private fun turnedCorner(point: Pair<Double, Double>, layer: Layer): Point2D {
    val turn = AffineTransform.getRotateInstance(Math.toRadians(layer.rotation), layer.x + layer.width / 2, layer.y + layer.height / 2)

    return turn.transform(Point2D.Double(point.first, point.second), null)
}

private fun Box.area() = width * height

/** The readers of a text's geometry read the turned words: the lines, their pieces, and what lies near them. */
class TurnedWordsTest {
    private val level = headline(0.0)

    private val levelLines = textLineBoxes(level, context)

    @Test
    fun `a headline at minus and plus 6 degrees has every corner of every line, turned about the layer's center, in the union of the pieces`() {
        assertTrue(levelLines.size >= 2, "the headline sets in more than one line: $levelLines")

        for (degrees in listOf(-6.0, 6.0)) {
            val layer = headline(degrees)
            val pieces = textLineBoxes(layer, context)

            for (line in levelLines)
                for (corner in line.corners()) {
                    val at = turnedCorner(corner, layer)
                    assertTrue(pieces.any { it.holds(at.x, at.y) }, "$degrees degrees: the corner $corner turned to $at lies in no piece")
                }

            assertTrue(pieces.size > levelLines.size, "$degrees degrees: a turned line is covered by more than one piece: ${pieces.size}")
        }
    }

    @Test
    fun `the pieces of a turned line are no more than 135 percent of its area and no more than an eighth of a line taller than it`() {
        for (degrees in listOf(-6.0, 6.0)) {
            val layer = headline(degrees)

            for (line in levelLines) {
                val pieces = turnedCover(line, layer)

                assertTrue(pieces.sumOf { it.area() } <= 1.35 * line.area(), "$degrees degrees: ${pieces.sumOf { it.area() } / line.area()}")
                assertTrue(pieces.all { it.height <= line.height * (1 + EIGHTH) + SLACK }, "$degrees degrees: a piece is taller than an eighth of a line")
            }
        }
    }

    @Test
    fun `a layer that is not turned gives its boxes back as they are`() {
        val box = Box(10.0, 20.0, 30.0, 40.0)

        assertSame(box, turnedAbout(box, level))
        assertEquals(listOf(box), turnedCover(box, level))
        assertEquals(levelLines.size, textLineBoxes(level, context).size)
        assertEquals(levelLines, keepClearBoxes(listOf(level), context))
    }

    @Test
    fun `turnedAbout turns a box about the layer's center, as the check of the safe area turns it, and not about the box's own center`() {
        val line = levelLines.first()

        for (degrees in listOf(-30.0, -6.0, 6.0, 45.0)) {
            val layer = headline(degrees)
            val about = turnedAbout(line, layer)

            assertEquals(turnedBounds(line, layer), about)

            val own = turned(line, degrees)
            assertTrue(own != about, "a line box turned about its own center lies elsewhere: $own against $about")

            for (corner in line.corners()) {
                val at = turnedCorner(corner, layer)
                assertTrue(about.holds(at.x, at.y), "$degrees degrees: $corner")
            }
        }
    }

    @Test
    fun `a mark that is clear of the level lines but is crossed by a turned line now fails keepClearBoxes`() {
        val turned = headline(-6.0)
        val line = levelLines.first()
        val rightEnd = turnedCorner(line.x + line.width to line.y, turned)
        // A mark just above the right end of the first line, where a headline that rises toward its end lifts it: clear of the level line.
        val mark = Box(line.x + line.width - 13.0, line.y - 10.0, 6.0, 6.0)

        assertTrue(rightEnd.y < mark.y - 6.0, "the right end of the line rises above the mark: ${rightEnd.y} against ${mark.y}")
        assertTrue(keepClearBoxes(listOf(level), context).none { it.overlaps(mark) }, "the mark is clear of the level lines: $mark")
        assertTrue(keepClearBoxes(listOf(turned), context).any { it.overlaps(mark) }, "the turned line crosses the mark: $mark")
    }

    @Test
    fun `overlapProblems flags a subheadline that a turned corner of the headline reaches, and not the same one under the level headline`() {
        val ink = measureLayer(level, context).bounds
        val sub = text("subheadline", "Fresh every day", ink.y + ink.height + 10.0, height = 100.0)
        val problemsLevel = overlapProblems(documentOf(level, sub), context, format)
        val problemsTurned = overlapProblems(documentOf(headline(-6.0), sub), context, format)

        assertEquals(emptyList(), problemsLevel, "the level headline keeps its distance from the subheadline")
        assertEquals(1, problemsTurned.size, problemsTurned.toString())
        assertTrue(problemsTurned.single().startsWith("headline and subheadline are"), problemsTurned.single())
    }

    @Test
    fun `the words on a tinted photograph are judged by the turned box, so a photograph that only the turned corner reaches counts`() {
        val tone = ImageTone(ToneMode.TINTED, "#808080", 100)
        val picture = Layer.Image(
            id = "hero", name = "hero", slot = "hero", x = 700.0, y = 40.0, width = 200.0, height = 50.0, asset = "hero/proof", tone = tone
        )
        val gray = "#808080"

        assertEquals(emptyList(), tintGroundProblems(documentOf(picture, text("headline", "Make mornings", 100.0, color = gray)), context))
        assertEquals(
            1,
            tintGroundProblems(documentOf(picture, text("headline", "Make mornings", 100.0, rotation = -6.0, color = gray)), context).size
        )
    }
}
