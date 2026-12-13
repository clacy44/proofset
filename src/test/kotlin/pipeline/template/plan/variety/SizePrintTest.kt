package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val onTheRight = Place(0.6, 0.0, 1.0, 1.0)

/** What a document's print says of the photograph a person sees and of the words. */
class SizePrintTest {
    @Test
    fun `a photograph on the right of words on the left stands at the end and takes the share of the frame it covers`() {
        val print = printOf(Arrangement(onTheRight, 0.25, 0.5))

        assertEquals(PhotoEdge.END, print.edge)
        assertEquals(0.4, print.share, 0.001)
        assertEquals(0.25, print.wordsX, 0.001)
        assertEquals(0.5, print.wordsY, 0.001)
        assertFalse(print.overPhoto, "the headline stands on the ground")
        assertFalse(print.turned, "the headline is level")
    }

    @Test
    fun `the photograph on the left, above and below the words stands at the start, the top and the bottom`() {
        assertEquals(PhotoEdge.START, printOf(Arrangement(Place(0.0, 0.0, 0.4, 1.0), 0.75, 0.5)).edge)
        assertEquals(PhotoEdge.TOP, printOf(Arrangement(Place(0.0, 0.0, 1.0, 0.4), 0.5, 0.5)).edge)
        assertEquals(PhotoEdge.BOTTOM, printOf(Arrangement(Place(0.0, 0.6, 1.0, 1.0), 0.5, 0.5)).edge)
    }

    @Test
    fun `a photograph that the words stand on is behind them, and with no photograph there is no edge and no share`() {
        val behind = printOf(Arrangement(WHOLE_FRAME, 0.5, 0.5))
        val none = sizePrintOf(
            CreativeDocument(
                artboard = Artboard(width = 1200, height = 600, safeArea = defaultSafeArea(1200, 600)),
                layers = listOf(documentOf(1200, 600, Arrangement(WHOLE_FRAME, 0.5, 0.5)).layers.last())
            )
        )

        assertEquals(PhotoEdge.BEHIND, behind.edge)
        assertEquals(1.0, behind.share, 0.001)
        assertEquals(PhotoEdge.NONE, none.edge)
        assertEquals(0.0, none.share, 0.0)
    }

    @Test
    fun `a fade hides the photograph from its midline toward its solid side, and the words on the hidden side are not on the photograph`() {
        val plain = printOf(Arrangement(WHOLE_FRAME, 0.8, 0.5))
        val faded = printOf(Arrangement(WHOLE_FRAME, 0.8, 0.5, panels = listOf(panelOver(1200, 600, fadeToTheRight))))

        assertEquals(PhotoEdge.BEHIND, plain.edge, "positive control: with no fade the words stand on the photograph")
        assertEquals(1.0, plain.share, 0.001)
        assertEquals(0.5, faded.share, 0.03)
        assertEquals(PhotoEdge.START, faded.edge)
        assertFalse(faded.overPhoto, "the headline stands on the hidden half")
    }

    @Test
    fun `a panel hides the photograph from half opaque, and a panel under half opaque does not`() {
        val whole = Fill.Solid("#000000")

        val hidden = printOf(Arrangement(onTheRight, 0.25, 0.5, panels = listOf(panelOver(1200, 600, whole, opacity = 0.5))))
        val shown = printOf(Arrangement(onTheRight, 0.25, 0.5, panels = listOf(panelOver(1200, 600, whole, opacity = 0.49))))

        assertEquals(PhotoEdge.NONE, hidden.edge)
        assertEquals(0.0, hidden.share, 0.0)
        assertEquals(PhotoEdge.END, shown.edge)
        assertEquals(0.4, shown.share, 0.001)
    }

    @Test
    fun `the photograph's own mask and a rider of the seam are read as they are drawn, the mask cutting the photograph and the rider leaving it whole`() {
        val cut = printOf(Arrangement(onTheRight, 0.25, 0.5, mask = diagonalMask))
        val ridden = printOf(Arrangement(onTheRight, 0.25, 0.5, riders = true))

        assertEquals(0.2, cut.share, 0.01)
        assertEquals(0.4, ridden.share, 0.0001)
        assertEquals(PhotoEdge.END, ridden.edge)
    }

    @Test
    fun `the headline lies on the photograph when more than a quarter of its box does, and not when less`() {
        val over = printOf(Arrangement(Place(0.2, 0.0, 1.0, 1.0), 0.4, 0.5))
        val beside = printOf(Arrangement(onTheRight, 0.25, 0.5))
        val touching = printOf(Arrangement(Place(0.4, 0.0, 1.0, 1.0), 0.4, 0.5))

        assertTrue(over.overPhoto)
        assertFalse(beside.overPhoto, "positive control: the same headline on the ground")
        assertTrue(touching.overPhoto, "the photograph reaches the middle of the headline's box, which is half of it")
        assertFalse(printOf(Arrangement(Place(0.48, 0.0, 1.0, 1.0), 0.4, 0.5)).overPhoto, "the photograph covers a fifth of the headline's box")
    }

    @Test
    fun `a headline is turned from two degrees, and a level one is not`() {
        assertTrue(printOf(Arrangement(onTheRight, 0.25, 0.5, headlineAngle = 2.0)).turned)
        assertTrue(printOf(Arrangement(onTheRight, 0.25, 0.5, headlineAngle = -12.0)).turned)
        assertFalse(printOf(Arrangement(onTheRight, 0.25, 0.5, headlineAngle = 1.9)).turned, "positive control: just under two degrees is level")
    }

    @Test
    fun `words of any layer but the four of the words' block, and hidden ones, do not move the middle of the words`() {
        val document = documentOf(1200, 600, Arrangement(onTheRight, 0.25, 0.5))
        val stray = Layer.Logo(id = "logo", name = "logo", slot = "logo", x = 1000.0, y = 500.0, width = 100.0, height = 50.0)
        val hidden = Layer.Text(
            id = "subheadline-2",
            name = "subheadline",
            slot = "subheadline",
            visible = false,
            x = 1100.0,
            y = 550.0,
            width = 50.0,
            height = 20.0,
            text = "x",
            font = document.layers.filterIsInstance<Layer.Text>().first().font,
            fontSize = 10.0,
            color = "#000000"
        )
        val base = sizePrintOf(document)
        val more = sizePrintOf(document.copy(layers = document.layers + stray + hidden))

        assertEquals(base, more)
        assertEquals(ShapeKind.RECT, document.layers.filterIsInstance<Layer.Shape>().first().shape, "positive control: the document holds its ground")
    }
}
