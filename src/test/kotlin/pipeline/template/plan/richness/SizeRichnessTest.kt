package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.badgeLayer
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.render.textLayer
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SIDE = 1000.0

/** Each of the five terms of one built size, on hand-built documents of a square size. */
class SizeRichnessTest {
    private val area = Area(0, 0, 6, 6)

    private fun panel(shape: PanelShape = PanelShape.RECT, opacity: Int = 100) = Panel(shape, area, Role.PRIMARY, opacity, false)

    private fun planWith(panels: List<Panel>, mask: PictureMask = PictureMask.NONE): LayoutPlan =
        basePlan.withShape(AspectClass.SQUARE) {
            it.copy(panels = panels, picture = Picture(area, mask, PictureFocus.CENTER, 100))
        }

    private fun hero(x: Double, y: Double, width: Double, height: Double, mask: Mask? = null): Layer =
        imageLayer("hero", "hero/proof", x, y, width, height, mask = mask).copy(slot = "hero")

    private fun device(number: Int, x: Double, y: Double, width: Double, height: Double, kind: ShapeKind = ShapeKind.RECT) =
        shapeLayer("panel-$number", kind, x, y, width, height, fill = solid("#ff0000")).copy(slot = "panel-$number")

    private fun glass(number: Int, x: Double, y: Double) = device(number, x, y, 400.0, 400.0).copy(opacity = 0.5)

    private fun ground(): Layer = shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, SIDE, SIDE, fill = solid("#ffffff"))
        .copy(slot = "background")

    private fun words(slot: String, size: Double, x: Double = 0.0, y: Double = 900.0, width: Double = SIDE): Layer.Text =
        textLayer(slot, "Words", x, y, width, size * 1.2, size).copy(slot = slot)

    private fun terms(document: CreativeDocument, plan: LayoutPlan): Map<RichnessTerm, Double> =
        sizeRichnessOf(document, plan, AspectClass.SQUARE, "test").terms

    @Test
    fun `with no device the kinds term counts the shaped window and nothing else`() {
        val document = doc(1000, 1000, ground(), hero(100.0, 100.0, 400.0, 400.0, Mask(ShapeKind.ARCH)))

        assertEquals(0.25, terms(document, planWith(emptyList(), PictureMask.ARCH)).getValue(RichnessTerm.KINDS))
        assertEquals(0.0, terms(document, planWith(emptyList(), PictureMask.NONE)).getValue(RichnessTerm.KINDS))
    }

    @Test
    fun `four kinds make the kinds term whole, a solid, a see-through and a line device and a badge`() {
        val plan = planWith(listOf(panel(), panel(opacity = 50), panel(PanelShape.RING)))
        val document = doc(
            1000,
            1000,
            ground(),
            device(1, 0.0, 0.0, 100.0, 100.0),
            device(2, 200.0, 0.0, 100.0, 100.0),
            device(3, 400.0, 0.0, 100.0, 100.0, ShapeKind.ELLIPSE),
            badgeLayer("badge", BadgeShape.CIRCLE, listOf("New"), 700.0, 700.0, 100.0, 100.0, 20.0, solid("#00ff00"), "#000000")
        )

        assertEquals(1.0, terms(document, plan).getValue(RichnessTerm.KINDS))
    }

    @Test
    fun `a device across the edge of the window by half is a crossing, and one only five percent inside is not`() {
        val plan = planWith(listOf(panel()))
        val window = hero(100.0, 100.0, 400.0, 400.0)
        val half = doc(1000, 1000, ground(), window, device(1, 300.0, 100.0, 400.0, 400.0))
        val sliver = doc(1000, 1000, ground(), window, device(1, 480.0, 100.0, 400.0, 400.0))
        val inside = doc(1000, 1000, ground(), window, device(1, 150.0, 150.0, 100.0, 100.0))

        assertEquals(0.5, terms(half, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.0, terms(sliver, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.0, terms(inside, plan).getValue(RichnessTerm.CROSSING))
    }

    @Test
    fun `two crossing devices make the crossing term whole, and a size with no window has none`() {
        val plan = planWith(listOf(panel(), panel()))
        val window = hero(100.0, 100.0, 400.0, 400.0)
        val both = doc(1000, 1000, ground(), window, device(1, 300.0, 100.0, 400.0, 100.0), device(2, 300.0, 300.0, 400.0, 100.0))
        val noWindow = doc(1000, 1000, ground(), device(1, 300.0, 100.0, 400.0, 100.0))

        assertEquals(1.0, terms(both, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.0, terms(noWindow, plan).getValue(RichnessTerm.CROSSING))
    }

    @Test
    fun `two devices that overlap are one pair, and a pair needs five percent of the smaller one`() {
        val plan = planWith(listOf(panel(), panel(opacity = 50)))
        val over = doc(1000, 1000, ground(), device(1, 0.0, 0.0, 400.0, 400.0), glass(2, 200.0, 200.0))
        val touching = doc(1000, 1000, ground(), device(1, 0.0, 0.0, 400.0, 400.0), glass(2, 390.0, 390.0))
        val apart = doc(1000, 1000, ground(), device(1, 0.0, 0.0, 100.0, 100.0), glass(2, 500.0, 500.0))

        assertEquals(0.5, terms(over, plan).getValue(RichnessTerm.LAYERED))
        assertEquals(0.0, terms(touching, plan).getValue(RichnessTerm.LAYERED))
        assertEquals(0.0, terms(apart, plan).getValue(RichnessTerm.LAYERED))
    }

    @Test
    fun `two seen opaque devices that overlap do layer, and a device hidden under another does not`() {
        val plan = planWith(listOf(panel(), panel()))
        val stacked = doc(1000, 1000, ground(), device(1, 0.0, 0.0, 400.0, 400.0), device(2, 200.0, 200.0, 400.0, 400.0))
        val hidden = doc(1000, 1000, ground(), device(1, 100.0, 100.0, 100.0, 100.0), device(2, 0.0, 0.0, 400.0, 400.0))

        assertEquals(0.5, terms(stacked, plan).getValue(RichnessTerm.LAYERED))
        assertEquals(0.0, terms(hidden, plan).getValue(RichnessTerm.LAYERED))
    }

    @Test
    fun `the rectangle that holds the headline is the holder of the words and not a device`() {
        val plan = planWith(listOf(panel(), panel()))
        val holder = device(1, 0.0, 800.0, SIDE, 200.0)
        val document = doc(1000, 1000, ground(), holder, device(2, 0.0, 0.0, 100.0, 100.0), words("headline", 60.0))

        assertEquals(1, devicesOf(document, plan, AspectClass.SQUARE).size)
    }

    @Test
    fun `the circles of an arcs panel are one device and the small shapes of a texture are one device`() {
        val plan = planWith(listOf(panel(PanelShape.ARCS), panel(PanelShape.DOTS)))
        val arcs = listOf("panel-1", "panel-1-arc2", "panel-1-arc3").mapIndexed { i, slot ->
            shapeLayer(slot, ShapeKind.ELLIPSE, 100.0 * i, 100.0 * i, 400.0 - 100.0 * i, 400.0 - 100.0 * i).copy(slot = slot)
        }
        val dots = listOf("panel-2-m1", "panel-2-m2", "panel-2-m3").mapIndexed { i, slot ->
            shapeLayer(slot, ShapeKind.ELLIPSE, 600.0 + 100.0 * i, 600.0, 50.0, 50.0, fill = solid("#000000")).copy(slot = slot)
        }
        val document = doc(1000, 1000, ground(), *arcs.toTypedArray(), *dots.toTypedArray())

        assertEquals(
            listOf(LayerKind.LINE, LayerKind.TEXTURE),
            devicesOf(document, plan, AspectClass.SQUARE).map { it.kind }
        )
    }

    @Test
    fun `a headline three times the line under it with an accent makes the type contrast whole`() {
        val plan = planWith(emptyList())
        val accent = TextAccent(AccentLine.LAST, "#ff0000")
        val big = words("headline", 90.0, y = 100.0).copy(accent = accent)
        val small = words("subheadline", 30.0, y = 300.0)
        val plain = words("headline", 90.0, y = 100.0)
        val flat = words("headline", 40.0, y = 100.0)

        assertEquals(1.0, terms(doc(1000, 1000, ground(), big, small), plan).getValue(RichnessTerm.TYPE_CONTRAST), 1e-9)
        assertEquals(0.6, terms(doc(1000, 1000, ground(), plain, small), plan).getValue(RichnessTerm.TYPE_CONTRAST), 1e-9)
        assertEquals(0.0, terms(doc(1000, 1000, ground(), flat, small), plan).getValue(RichnessTerm.TYPE_CONTRAST), 1e-9)
    }

    @Test
    fun `with no line under it only the accent counts, and with no headline the term is nothing`() {
        val plan = planWith(emptyList())
        val accent = TextAccent(AccentLine.LAST, "#ff0000")
        val accented = words("headline", 90.0).copy(accent = accent)

        assertEquals(0.4, terms(doc(1000, 1000, ground(), accented), plan).getValue(RichnessTerm.TYPE_CONTRAST), 1e-9)
        assertEquals(0.0, terms(doc(1000, 1000, ground(), words("subheadline", 30.0)), plan).getValue(RichnessTerm.TYPE_CONTRAST))
    }

    @Test
    fun `an empty band of a third of the artboard makes the empty band term nothing, and none makes it whole`() {
        val plan = planWith(emptyList())
        val third = doc(1000, 1000, ground(), words("headline", 60.0, x = 0.0, y = 0.0, width = SIDE * 2 / 3))
        val none = doc(1000, 1000, ground(), words("headline", 60.0, x = 0.0, y = 0.0, width = SIDE))

        assertEquals(0.0, terms(third, plan).getValue(RichnessTerm.EMPTY_BAND), 1e-9)
        assertEquals(1.0, terms(none, plan).getValue(RichnessTerm.EMPTY_BAND), 1e-9)
    }

    @Test
    fun `a device drawn before the picture and wholly inside its window is hidden and counts for nothing`() {
        val plan = planWith(listOf(panel()), PictureMask.NONE)
        val hidden = doc(1000, 1000, ground(), device(1, 150.0, 150.0, 100.0, 100.0), hero(100.0, 100.0, 400.0, 400.0))
        val shown = doc(1000, 1000, ground(), hero(100.0, 100.0, 400.0, 400.0), device(1, 150.0, 150.0, 100.0, 100.0))

        assertEquals(emptyList(), devicesOf(hidden, plan, AspectClass.SQUARE).map { it.kind })
        assertEquals(0.0, terms(hidden, plan).getValue(RichnessTerm.KINDS))
        assertEquals(1, devicesOf(shown, plan, AspectClass.SQUARE).size)
    }

    @Test
    fun `a device behind the edge of the picture shows only what is outside it, and does not cross`() {
        val plan = planWith(listOf(panel()))
        val behind = doc(1000, 1000, ground(), device(1, 300.0, 100.0, 400.0, 400.0), hero(100.0, 100.0, 400.0, 400.0))
        val devices = devicesOf(behind, plan, AspectClass.SQUARE)

        assertEquals(1, devices.size)
        assertEquals(80000.0, devices.single().size, 1.0)
        assertEquals(0.0, terms(behind, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.25, terms(behind, plan).getValue(RichnessTerm.KINDS))
    }

    @Test
    fun `a device with less than a tenth showing is not seen, and one with a tenth showing is`() {
        val plan = planWith(listOf(panel()))
        val window = hero(100.0, 100.0, 400.0, 400.0)
        val almost = doc(1000, 1000, ground(), device(1, 120.0, 100.0, 400.0, 400.0), window)
        val enough = doc(1000, 1000, ground(), device(1, 460.0, 100.0, 400.0, 400.0), window)

        assertEquals(0, devicesOf(almost, plan, AspectClass.SQUARE).size)
        assertEquals(1, devicesOf(enough, plan, AspectClass.SQUARE).size)
    }

    @Test
    fun `a see-through shape drawn after a device does not hide it, and an opaque one does`() {
        val plan = planWith(listOf(panel(), panel(opacity = 50)))
        val under = device(1, 100.0, 100.0, 200.0, 200.0)
        val glass = device(2, 0.0, 0.0, 600.0, 600.0).copy(opacity = 0.5)
        val holder = device(2, 0.0, 0.0, 600.0, 600.0)

        assertEquals(2, devicesOf(doc(1000, 1000, ground(), under, glass), plan, AspectClass.SQUARE).size)
        assertEquals(1, devicesOf(doc(1000, 1000, ground(), under, holder), plan, AspectClass.SQUARE).size)
    }

    @Test
    fun `over a picture that fills the artboard a seen device counts as half a crossing, and four make the term whole`() {
        val plan = planWith(List(4) { panel() })
        val full = hero(0.0, 0.0, SIDE, SIDE)
        val one = doc(1000, 1000, ground(), full, device(1, 100.0, 100.0, 100.0, 100.0))
        val two = doc(1000, 1000, ground(), full, device(1, 100.0, 100.0, 100.0, 100.0), device(2, 400.0, 400.0, 100.0, 100.0))
        val four = doc(
            1000,
            1000,
            ground(),
            full,
            device(1, 100.0, 100.0, 100.0, 100.0),
            device(2, 400.0, 400.0, 100.0, 100.0),
            device(3, 600.0, 100.0, 100.0, 100.0),
            device(4, 100.0, 600.0, 100.0, 100.0)
        )
        val behind = doc(1000, 1000, ground(), device(1, 100.0, 100.0, 100.0, 100.0), full)

        assertEquals(0.25, terms(one, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.5, terms(two, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(1.0, terms(four, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.0, terms(behind, plan).getValue(RichnessTerm.CROSSING))
    }

    @Test
    fun `a picture that covers ninety five percent of the artboard leaves no outside, and one that covers less does`() {
        val plan = planWith(listOf(panel()))
        val nearly = doc(1000, 1000, ground(), hero(0.0, 0.0, SIDE, 960.0), device(1, 100.0, 900.0, 200.0, 200.0))
        val less = doc(1000, 1000, ground(), hero(0.0, 0.0, SIDE, 900.0), device(1, 100.0, 800.0, 200.0, 200.0))

        assertEquals(0.25, terms(nearly, plan).getValue(RichnessTerm.CROSSING))
        assertEquals(0.5, terms(less, plan).getValue(RichnessTerm.CROSSING))
    }

    @Test
    fun `the weights add up to one and a size is the weighted sum of its terms`() {
        assertEquals(1.0, RichnessTerm.entries.sumOf { it.weight }, 1e-9)

        val size = SizeRichness(RichnessTerm.entries.associateWith { 0.5 })

        assertEquals(0.5, size.value, 1e-9)
    }
}
