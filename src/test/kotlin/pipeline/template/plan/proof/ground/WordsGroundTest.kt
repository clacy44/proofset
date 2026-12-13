package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.draw.fontBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.rules.tintExtremes
import java.awt.Color
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WHITE = "#FFFFFF"
private const val BLACK = "#000000"

private val display = FontRef("brand:display", 700)

private fun shape(
    slot: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    fill: ColorRef? = null,
    stroke: Stroke? = null,
    kind: ShapeKind = ShapeKind.RECT,
    opacity: Double = 1.0
) = Layer.Shape(
    id = slot,
    name = slot,
    slot = slot,
    x = x,
    y = y,
    width = width,
    height = height,
    opacity = opacity,
    shape = kind,
    fill = fill?.let { Fill.Solid(it) },
    stroke = stroke
)

private fun words(
    text: String,
    align: HAlign = HAlign.LEFT,
    color: ColorRef = BLACK,
    accent: TextAccent? = null,
    x: Double = 100.0,
    width: Double = 800.0
) = Layer.Text(
    id = "headline",
    name = "headline",
    slot = "headline",
    x = x,
    y = 100.0,
    width = width,
    height = 300.0,
    text = text,
    font = display,
    fontSize = 80.0,
    align = align,
    color = color,
    accent = accent
)

private fun documentOf(vararg layers: Layer, background: ColorRef? = WHITE) = CreativeDocument(
    artboard = Artboard(width = 1000, height = 600, background = background, safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
    layers = layers.toList()
)

private fun measure(document: CreativeDocument) =
    wordsGroundMeasures(document, migasol.tokens, exampleFonts, AspectClass.SQUARE, "test").single()

private val context = RenderContext(migasol.tokens, exampleFonts, { null }, Locale.ROOT)

class WordsGroundTest {
    @Test
    fun `the word a word accent sets apart is judged in the accent color it is drawn in, and a line accent and a word that reads are as they were`() {
        val faint = TextAccent(AccentLine.LAST, "#FEFEFE", AccentTarget.LAST_WORD)
        val dark = faint.copy(color = "#222222")

        assertTrue(measure(documentOf(words("Make mornings golden"))).worst > 20.0, "control: with no accent the words read on the white ground")
        assertTrue(measure(documentOf(words("Make mornings golden", accent = faint))).worst < 1.1, "the last word is drawn in a color the ground does not carry: it is judged in it")
        assertTrue(measure(documentOf(words("Make mornings golden", accent = dark))).worst > 15.0, "a word accent that reads on its ground leaves the words judged as they were")
    }

    @Test
    fun `words on a plain ground have the contrast of the two colors and no step`() {
        val found = measure(documentOf(words("Make mornings golden")))
        assertEquals(21.0, found.worst, 0.01)
        assertEquals(GROUND_NAME, found.worstLayer)
        assertEquals(neededContrast(80.0, 700), found.needed)
        assertEquals(1.0, found.calm)
        assertNull(found.calmLayer)
        assertEquals("headline", found.slot)
    }

    @Test
    fun `a turned headline is judged under its turned lines, and a bar that clears the level lines but lies under the turned line is a fault`() {
        val level = words("Make mornings golden")
        val turned = level.copy(rotation = -6.0)
        val line = textLineBoxes(level, context).first()
        val turn = AffineTransform.getRotateInstance(Math.toRadians(turned.rotation), turned.x + turned.width / 2, turned.y + turned.height / 2)
        val rightEnd = turn.transform(Point2D.Double(line.x + line.width, line.y), null)
        // A bar just above the right end of the first line, where a headline that rises toward its end lifts it: clear of the level line.
        val bar = shape("panel-1", line.x + line.width - 14.0, line.y - 10.0, 8.0, 8.0, BLACK)

        assertTrue(rightEnd.y < bar.y - 6.0, "the right end of the line rises above the bar: ${rightEnd.y} against ${bar.y}")
        assertEquals(21.0, measure(documentOf(bar, level)).worst, 0.01, "the level line is clear of the bar")
        assertEquals(1.0, measure(documentOf(bar, turned)).worst, 0.001, "the turned line lies under the bar")
        assertTrue(textLineBoxes(turned, context).size > textLineBoxes(level, context).size, "a turned line is read as several pieces")
    }

    @Test
    fun `a shape in the color of the words under part of a line makes the line unreadable and the ground steep, and a bar that lies elsewhere does not`() {
        val under = measure(documentOf(shape("panel-1", 300.0, 90.0, 40.0, 300.0, BLACK), words("Make mornings golden")))
        assertEquals(1.0, under.worst, 0.001)
        assertEquals("panel 1", under.worstLayer)
        assertEquals(21.0, under.calm, 0.01)
        assertEquals("panel 1", under.calmLayer)
        val beside = measure(documentOf(shape("panel-1", 300.0, 410.0, 40.0, 100.0, BLACK), words("Make mornings golden")))
        assertEquals(21.0, beside.worst, 0.01, "a bar below the words is not under them")
        assertEquals(1.0, beside.calm)
    }

    @Test
    fun `a line in the color of the words across a line of them is the same fault, and a line never replaces the ground`() {
        val ink = Stroke(BLACK, 30.0)
        val across = measure(documentOf(shape("panel-1", 60.0, 60.0, 800.0, 80.0, stroke = ink), words("Make mornings golden")))
        assertEquals(1.0, across.worst, 0.001)
        assertEquals("panel 1", across.worstLayer)
        val wide = measure(documentOf(shape("panel-1", -400.0, -400.0, 2000.0, 1600.0, stroke = Stroke(BLACK, 2400.0)), words("Make mornings golden")))
        assertEquals(1.0, wide.worst, 0.001, "a line that holds the whole line of words still adds its color to the ground")
    }

    @Test
    fun `a faint shape under part of a line passes, as the extremes of the blend predict, and its step is calm`() {
        val found = measure(
            documentOf(shape("panel-1", 300.0, 90.0, 400.0, 300.0, BLACK, kind = ShapeKind.ELLIPSE, opacity = 0.15), words("Make mornings golden"))
        )
        val faint = Color(217, 217, 217)
        assertEquals(contrastRatio(Color.BLACK, faint), found.worst, 0.001, "black words on 15 percent black over white are the worst case")
        assertEquals("panel 1", found.worstLayer)
        assertEquals(contrastRatio(Color.WHITE, faint), found.calm, 0.001)
        assertTrue(found.calm <= CALM_GROUND_MAX, found.calm.toString())
        assertTrue(found.worst >= found.needed)
    }

    @Test
    fun `a tinted photograph under the words gives the verdicts of its tint extremes, as PlanTint counts them`() {
        val tone = ImageTone(ToneMode.TINTED, "#1E3A5F", 70)
        val picture = Layer.Image(
            id = "hero", name = "hero", slot = "hero", x = 0.0, y = 0.0, width = 1000.0, height = 600.0, asset = "hero/proof", tone = tone
        )
        val extremes = tintExtremes(Color(0x1E, 0x3A, 0x5F), 70)
        val found = measure(documentOf(picture, words("Make mornings golden", color = WHITE)))
        val expected = minOf(contrastRatio(Color.WHITE, extremes.overBlack), contrastRatio(Color.WHITE, extremes.overWhite))
        assertEquals(expected, found.worst, 1e-9)
        assertEquals("the picture", found.worstLayer)
    }

    @Test
    fun `a photograph that is not tinted under the words is not judged, because geometry cannot certify pixels it has not seen`() {
        val picture = Layer.Image(id = "hero", name = "hero", slot = "hero", x = 0.0, y = 0.0, width = 1000.0, height = 600.0, asset = "hero/proof")

        for (color in listOf(BLACK, WHITE))
            assertEquals(
                emptyList(),
                wordsGroundMeasures(documentOf(picture, words("Make mornings golden", color = color)), migasol.tokens, exampleFonts, AspectClass.SQUARE, "test"),
                color
            )

        val beside = wordsGroundMeasures(
            documentOf(picture.copy(width = 90.0), words("Make mornings golden")),
            migasol.tokens,
            exampleFonts,
            AspectClass.SQUARE,
            "test"
        )
        assertEquals(1, beside.size, "a photograph that does not reach the words leaves them judged")
    }

    @Test
    fun `a scrim over a photograph under part of the words does not make them judged, and an opaque panel over all of the line does`() {
        val picture = Layer.Image(id = "hero", name = "hero", slot = "hero", x = 0.0, y = 0.0, width = 1000.0, height = 600.0, asset = "hero/proof")
        val scrim = shape("panel-1", 0.0, 0.0, 1000.0, 600.0, BLACK, opacity = 0.6)
        assertEquals(emptyList(), wordsGroundMeasures(documentOf(picture, scrim, words("Make mornings golden", color = WHITE)), migasol.tokens, exampleFonts, AspectClass.SQUARE, "test"))
        val panel = shape("panel-2", 50.0, 50.0, 900.0, 400.0, WHITE)
        assertEquals(1, wordsGroundMeasures(documentOf(picture, scrim, panel, words("Make mornings golden")), migasol.tokens, exampleFonts, AspectClass.SQUARE, "test").size)
    }

    @Test
    fun `the calm ground is asked of the small texts only`() {
        val bar = shape("panel-1", 300.0, 90.0, 40.0, 300.0, "#808080")
        val headline = measure(documentOf(bar, words("Make mornings golden")))
        assertTrue(headline.calm > CALM_GROUND_MAX && !headline.small, "the headline's ground is steep and the headline is exempt")
        assertEquals(emptyList(), wordsGroundFindings(listOf(headline)).filter { it.kind == Kind.WORDS_GROUND_CALM })
        val eyebrow = measure(documentOf(bar, words("Make mornings golden").copy(id = "eyebrow", slot = "eyebrow")))
        assertTrue(eyebrow.small)
        assertEquals(1, wordsGroundFindings(listOf(eyebrow)).count { it.kind == Kind.WORDS_GROUND_CALM })
    }

    @Test
    fun `an opaque panel that holds the whole line replaces the photograph under it`() {
        val picture = Layer.Image(id = "hero", name = "hero", slot = "hero", x = 0.0, y = 0.0, width = 1000.0, height = 600.0, asset = "hero/proof")
        val panel = shape("panel-1", 50.0, 50.0, 900.0, 400.0, WHITE)
        val found = measure(documentOf(picture, panel, words("Make mornings golden")))
        assertEquals(21.0, found.worst, 0.01)
        assertEquals("panel 1", found.worstLayer)
        assertEquals(1.0, found.calm, "the panel holds the line: nothing changes under it")
    }

    @Test
    fun `a line that an accent colors is judged in the accent color`() {
        val plain = measure(documentOf(words("Alpha Beta Gamma Delta", x = 100.0, width = 300.0)))
        assertEquals(21.0, plain.worst, 0.01)
        val accented = measure(
            documentOf(words("Alpha Beta Gamma Delta", x = 100.0, width = 300.0, accent = TextAccent(AccentLine.LAST, WHITE)))
        )
        assertEquals(1.0, accented.worst, 0.001, "the last line is white on white")
    }

    @Test
    fun `a line box starts and ends where the drawer sets the line, at each alignment and at the ascent and descent`() {
        val font = exampleFonts.resolve(display, migasol.tokens).font

        for (align in listOf(HAlign.LEFT, HAlign.RIGHT, HAlign.CENTER)) {
            val text = words("Hi", align = align)
            val metrics = checkNotNull(measureLayer(text, context).text)
            val width = metrics.lineWidths.single()

            val left = when (align) {
                HAlign.LEFT -> 100.0
                HAlign.CENTER -> 100.0 + (800.0 - width) / 2
                HAlign.RIGHT -> 100.0 + 800.0 - width
            }

            val vertical = fontBox(font, metrics.fontSize, 0.0)
            val top = metrics.baselines.single() - vertical.ascent
            val bottom = metrics.baselines.single() + vertical.descent
            fun worstWith(bar: Layer.Shape) = measure(documentOf(bar, text)).worst

            assertEquals(21.0, worstWith(shape("panel-1", left - 24.0, 0.0, 20.0, 600.0, BLACK)), 0.01, "${align.name} left of the line")
            assertEquals(1.0, worstWith(shape("panel-1", left - 24.0, 0.0, 30.0, 600.0, BLACK)), 0.001, "${align.name} over its start")
            assertEquals(21.0, worstWith(shape("panel-1", left + width + 4.0, 0.0, 20.0, 600.0, BLACK)), 0.01, "${align.name} right of the line")
            assertEquals(1.0, worstWith(shape("panel-1", left + width - 4.0, 0.0, 20.0, 600.0, BLACK)), 0.001, "${align.name} over its end")
            assertEquals(21.0, worstWith(shape("panel-1", 0.0, top - 24.0, 1000.0, 20.0, BLACK)), 0.01, "${align.name} above the line")
            assertEquals(1.0, worstWith(shape("panel-1", 0.0, top - 24.0, 1000.0, 26.0, BLACK)), 0.001, "${align.name} over its top")
            assertEquals(21.0, worstWith(shape("panel-1", 0.0, bottom + 4.0, 1000.0, 20.0, BLACK)), 0.01, "${align.name} below the line")
            assertEquals(1.0, worstWith(shape("panel-1", 0.0, bottom - 4.0, 1000.0, 20.0, BLACK)), 0.001, "${align.name} over its bottom")
        }
    }
}
