package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val OBSTACLES_DIR = "src/test/resources/layout-fill-plans/"

private val obstacleFixtures = listOf(
    "live1-1-arch.json",
    "live1-2-red-geometric.json",
    "live1-3-orbit.json",
    "live2-1-orbit.json",
    "live2-2-arch.json",
    "live2-3-diagonal-flash-script.json"
).map { OBSTACLES_DIR + it }

/** What the fill counts as held: which panels are devices, and that the fill and the airy count leave devices alone. */
class FillObstaclesTest {
    /** The example plan's square layout with its words in the lower left, so that the upper right is free of them. */
    private val layout: ShapeLayout = basePlan.layouts.square.copy(text = basePlan.layouts.square.text.copy(area = Area(0, 6, 6, 4)))

    private fun panel(
        shape: PanelShape,
        area: Area,
        opacity: Int = 100,
        color: Role = Role.ACCENT
    ) = Panel(shape, area, color, opacity, false)

    private fun device(panel: Panel): Boolean = isDevice(panel, layout)

    @Test
    fun `a panel is a device when it is not a mark or a line, hides what is under it, lies on four cells or more and is not the ground of the words`() {
        val far = Area(8, 0, 2, 2)
        assertTrue(device(panel(PanelShape.CIRCLE, far)))
        assertTrue(device(panel(PanelShape.BAND_UP, Area(6, 0, 6, 3))))
        assertTrue(device(panel(PanelShape.CIRCLE, far, opacity = 80)), "at the opacity the picture rules call a cover")
        assertFalse(device(panel(PanelShape.CIRCLE, far, opacity = 79)), "a panel that shows what is under it holds nothing")
        assertFalse(device(panel(PanelShape.CIRCLE, Area(8, 0, 3, 1))), "three cells are a speck")
        assertTrue(device(panel(PanelShape.CIRCLE, Area(8, 0, 4, 1))))
        assertFalse(device(panel(PanelShape.CIRCLE, Area(10, 0, 4, 1))), "two of its four cells are on the artboard")
        for (word in PanelShape.entries.filter { it.isMark || it.isLine }) {
            assertFalse(device(panel(word, Area(6, 0, 6, 4))), "$word is a mark or a line")
        }
    }

    @Test
    fun `the ground of the words is not a device, a panel that holds the words only in part or in the secondary color is`() {
        val holding = Area(0, 5, 12, 6)
        assertTrue(holding.holdsAll(layout.text.area))
        assertFalse(device(panel(PanelShape.RECT, holding)))
        assertFalse(device(panel(PanelShape.ROUNDED, holding)))
        assertTrue(device(panel(PanelShape.RECT, holding, color = Role.SECONDARY)))
        assertTrue(device(panel(PanelShape.RECT, Area(0, 6, 6, 2))), "it covers the words in part: it is a shape of its own")
        assertTrue(device(panel(PanelShape.ELLIPSE, holding)), "only a rect or a rounded panel is the ground")
    }

    @Test
    fun `the occupied areas are the areas of the layout and then the areas of its devices, in the order of its panels`() {
        val ring = panel(PanelShape.RING, Area(0, 0, 5, 5))
        val first = panel(PanelShape.CIRCLE, Area(8, 0, 2, 2))
        val dots = panel(PanelShape.DOTS, Area(6, 0, 6, 6))
        val second = panel(PanelShape.BAND_DOWN, Area(6, 2, 6, 3))
        val held = layout.copy(panels = listOf(ring, first, dots, second))
        assertEquals(areasOf(held) + listOf(first.area, second.area), occupiedAreas(held))
        assertEquals(areasOf(layout), occupiedAreas(layout.copy(panels = emptyList())))
    }

    @Test
    fun `a shape whose free room is held by devices is not airy, and a ring, dots or a see-through panel holds nothing`() {
        val plan = readPlan(OBSTACLES_DIR + "live2-1-orbit.json")
        val written = plan.layouts.tall
        val room = written.copy(
            picture = null,
            text = written.text.copy(area = Area(1, 0, 10, 4)),
            legal = LegalBlock(Area(1, 4, 10, 1)),
            panels = emptyList()
        )
        fun airy(panels: List<Panel>) = airyProblems(plan.copy(layouts = plan.layouts.copy(tall = room.copy(panels = panels))))
            .any { it.startsWith("tall:") }

        val held = Area(1, 5, 10, 7)
        assertTrue(airy(emptyList()), "positive control: the room is airy with no panel in it")
        assertFalse(airy(listOf(panel(PanelShape.CIRCLE, held))), "a circle holds seventy cells")
        assertEquals(freeCells(room).size - 70, freeCells(room.copy(panels = listOf(panel(PanelShape.CIRCLE, held)))).size)
        assertTrue(airy(listOf(panel(PanelShape.RING, held))))
        assertTrue(airy(listOf(panel(PanelShape.DOTS, held))))
        assertTrue(airy(listOf(panel(PanelShape.CIRCLE, held, opacity = 60))))
    }

    private fun acceptedOf(plan: LayoutPlan) = AcceptedPlan(plan, compiled(plan))

    /**
     * A device of two cells by two that lies on cells the fill gave the picture of [shape] in [plan] and on no other
     * area, as a plan with that circle in it; null when there is none or the written rules refuse the plan with it.
     */
    private fun withDeviceInPicturesRoom(plan: LayoutPlan, shape: AspectClass): Pair<LayoutPlan, Area>? {
        val before = plan.layouts[shape] ?: return null
        val written = before.picture?.area ?: return null
        val grown = fillPlan(acceptedOf(plan)).accepted.plan.layouts[shape]?.picture?.area ?: return null

        if (before.panels.size >= MAX_PANELS || grown == written)
            return null

        val others = occupiedAreas(before).filter { it !== written }

        for (y in grown.y until grown.bottom - 1)
            for (x in grown.x until grown.right - 1) {
                val block = Area(x, y, 2, 2)

                if (block.shares(written) || others.any { it.shares(block) })
                    continue

                val marked = plan.withShape(shape) { it.copy(panels = it.panels + Panel(PanelShape.CIRCLE, block, Role.ACCENT, 100, false)) }

                if (checkPlan(marked).isEmpty())
                    return marked to block
            }

        return null
    }

    @Test
    fun `the picture is not grown over a device, which the fill without the device does grow it over`() {
        var checked = 0
        val plans = obstacleFixtures.map { it to readPlan(it) } + systemSpecs.map { it.id to it.plan } + goodPlanFiles.map { it to readPlan(it) }

        for ((name, plan) in plans)
            for (shape in planShapes) {
                val (marked, block) = withDeviceInPicturesRoom(plan, shape) ?: continue
                val filled = checkNotNull(fillPlan(acceptedOf(marked)).accepted.plan.layouts[shape]?.picture?.area)
                assertFalse(filled.shares(block), "$name ${shape.name}: the picture $filled lies on the device $block")
                checked++
            }

        assertTrue(checked > 0, "positive control: a plan was found whose picture has room to grow into: $checked")
    }

    @Test
    fun `the portrait picture of flash-script keeps its width because a band lies behind it, and grows when the band is taken out`() {
        val written = systemSpecs.first { it.id == "flash-script" }.plan
        val picture = checkNotNull(written.layouts.portrait.picture).area
        val bare = written.withShape(AspectClass.PORTRAIT) { layout -> layout.copy(panels = layout.panels.filter { it.shape != PanelShape.BAND_UP }) }
        assertTrue(written.layouts.portrait.panels.any { it.shape == PanelShape.BAND_UP })
        assertEquals(picture, fillPlan(acceptedOf(written)).accepted.plan.layouts.portrait.picture?.area)
        assertNotEquals(picture, fillPlan(acceptedOf(bare)).accepted.plan.layouts.portrait.picture?.area)
    }
}
