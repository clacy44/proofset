package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.plan.ASKED_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.assertOwnWithPicture
import io.github.clacy44.creative.pipeline.template.plan.box
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.word
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How far the hero's edges may lie from the built-in's, in cells. */
private const val HERO_TOLERANCE = 1.5

/** How far the left, top and right edges of the text column may lie from the built-in's, in cells. */
private const val COLUMN_TOLERANCE = 1.0

class BuiltInPlanTest {
    private fun family(id: String): Template = assertNotNull(builtInTemplate(id), id)

    private fun plan(id: String): LayoutPlan = assertNotNull(builtInPlan(id), id)

    private fun made(id: String): Template = compiled(plan(id))

    private fun items(layout: ClassLayout): List<ItemSpec> = layout.stacks.flatMap { it.items }

    private fun slot(layout: ClassLayout, slot: String): ItemSpec = items(layout).first { it.slot == slot }

    private fun shapeOf(shape: AspectClass, template: Template): ClassLayout = template.layouts.getValue(shape)

    /**
     * The edges of [box] in cells, which are a twelfth of the width across and of the height down: left, top, right,
     * bottom.
     */
    private fun edges(box: Box, width: Double, height: Double): List<Double> =
        listOf(
            box.x / width * GRID,
            box.y / height * GRID,
            (box.x + box.width) / width * GRID,
            (box.y + box.height) / height * GRID
        )

    @Test
    fun `every built-in family has a plan of its own type and name, with an idea of the length the instructions ask for, and no other id has one`() {
        for (id in planFamilyIds) {
            val plan = plan(id)
            assertEquals(id, plan.type.name.lowercase(), id)
            assertEquals(family(id).name, plan.name, id)
            assertTrue(
                plan.idea.isNotBlank() && plan.idea.length <= ASKED_IDEA_LENGTH,
                "$id idea has ${plan.idea.length} characters"
            )
        }
        assertEquals(4, planFamilyIds.size)
        assertNull(builtInPlan("square"))
        assertNull(builtInPlan("made-aaaaaaaa"))
    }

    @Test
    fun `at the first preset of each shape the hero is within one and a half cells of the built-in's and the text column within one cell at its left, top and right`() {
        for (id in planFamilyIds) for (shape in planShapes) {
            val format = builtInFormats().first { aspectClassOf(it) == shape }
            val frame = frameOf(format)
            val own = shapeOf(shape, family(id))
            val made = shapeOf(shape, made(id))
            val where = "$id ${shape.word} ${format.id}"
            val ownHero = edges(frame.box(checkNotNull(own.hero).box), frame.width, frame.height)
            val madeHero = edges(frame.box(checkNotNull(made.hero).box), frame.width, frame.height)
            listOf("left", "top", "right", "bottom").forEachIndexed { i, edge ->
                assertTrue(
                    abs(madeHero[i] - ownHero[i]) <= HERO_TOLERANCE,
                    "$where hero $edge: plan ${madeHero[i]} cells, built-in ${ownHero[i]} cells"
                )
            }
            val ownMain = edges(frame.box(own.stacks.first { it.id == "main" }.box), frame.width, frame.height)
            val madeMain = edges(frame.box(made.stacks.first { it.id == "main" }.box), frame.width, frame.height)
            // The bottom edge is not held: the legal line leaves the column in a plan.
            listOf("left" to 0, "top" to 1, "right" to 2).forEach { (edge, i) ->
                assertTrue(
                    abs(madeMain[i] - ownMain[i]) <= COLUMN_TOLERANCE,
                    "$where main $edge: plan ${madeMain[i]} cells, built-in ${ownMain[i]} cells"
                )
            }
        }
    }

    @Test
    fun `the compiled layout keeps the built-in's background, picture mask, button color and radius and badge, and its text alignment, logo corner and separate button`() {
        for (id in planFamilyIds) for (shape in planShapes) {
            val own = shapeOf(shape, family(id))
            val made = shapeOf(shape, made(id))
            val where = "$id ${shape.word}"
            assertEquals(own.background, made.background, where)
            assertEquals(own.hero?.mask?.shape, made.hero?.mask?.shape, where)
            assertEquals(slot(own, "cta").cta!!.fill, slot(made, "cta").cta!!.fill, where)
            assertEquals(slot(own, "cta").cta!!.radius, slot(made, "cta").cta!!.radius, where)
            assertEquals(own.badge != null, made.badge != null, where)
            assertEquals(own.badge?.fill, made.badge?.fill, where)
            assertEquals(own.badge?.shape, made.badge?.shape, where)
            assertEquals(own.badge?.rotation, made.badge?.rotation, where)
            val ownMain = own.stacks.first { it.id == "main" }
            val madeMain = made.stacks.first { it.id == "main" }
            assertEquals(ownMain.align, madeMain.align, where)
            assertEquals(ownMain.valign, madeMain.valign, where)
            assertEquals(own.logo.anchor, made.logo.anchor, where)
            assertEquals(
                own.stacks.any { it.id == "cta" },
                made.stacks.any { it.id == "cta" },
                "$where separate button"
            )
            assertEquals(
                plan(id).layouts[shape]!!.button.area == null,
                own.stacks.none { it.id == "cta" },
                "$where button area"
            )
        }
    }

    @Test
    fun `the arch plans keep the primary outline of the picture window in every shape, in the same color and width`() {
        for (shape in planShapes) {
            val own = shapeOf(shape, family("arch")).hero!!
            val made = shapeOf(shape, made("arch")).hero!!
            assertNotNull(own.stroke, "built-in arch ${shape.word} has an outline on the picture")
            assertEquals(own.stroke, made.stroke, "planned arch ${shape.word}")
        }
    }

    @Test
    fun `the arch plans draw the sun and its halo as circles, one inside the other with the same center, as the built-in does`() {
        for (shape in planShapes) {
            val format = builtInFormats().first { aspectClassOf(it) == shape }
            val frame = frameOf(format)
            val own = shapeOf(shape, family("arch")).shapes
            val made = shapeOf(shape, made("arch")).shapes
            assertEquals(2, made.size, "planned arch ${shape.word}")
            for (circle in made) assertEquals(
                1.0,
                circle.box.aspect,
                "planned arch ${shape.word} ${circle.slot} is a true circle"
            )
            val ownEdges = own.map { edges(frame.box(it.box), frame.width, frame.height) }
            val madeEdges = made.map { edges(frame.box(it.box), frame.width, frame.height) }
            val (halo, sun) = madeEdges
            assertEquals(
                (halo[0] + halo[2]) / 2,
                (sun[0] + sun[2]) / 2,
                1e-3,
                "planned arch ${shape.word} centers, across"
            )
            assertEquals(
                (halo[1] + halo[3]) / 2,
                (sun[1] + sun[3]) / 2,
                1e-3,
                "planned arch ${shape.word} centers, down"
            )
            assertTrue(halo[2] - halo[0] > sun[2] - sun[0], "planned arch ${shape.word} halo is the larger")
            // The same center as the built-in's, to within a cell and a half either way.
            for (i in 0..1) {
                val ownCenter = ((ownEdges[i][0] + ownEdges[i][2]) / 2) to ((ownEdges[i][1] + ownEdges[i][3]) / 2)
                val madeCenter = ((madeEdges[i][0] + madeEdges[i][2]) / 2) to ((madeEdges[i][1] + madeEdges[i][3]) / 2)
                assertTrue(abs(ownCenter.first - madeCenter.first) <= HERO_TOLERANCE && abs(ownCenter.second - madeCenter.second) <= HERO_TOLERANCE, "planned arch ${shape.word} ${made[i].slot}: plan $madeCenter, built-in $ownCenter")
            }
        }
    }

    @Test
    fun `the orbit plans keep the accent ring and the square picture window in every shape, and draw the ring round the window`() {
        for (shape in planShapes) {
            val format = builtInFormats().first { aspectClassOf(it) == shape }
            val frame = frameOf(format)
            val own = shapeOf(shape, family("orbit"))
            val made = shapeOf(shape, made("orbit"))
            val ownRing = own.shapes.single { it.stroke != null }
            val madeRing = made.shapes.single { it.stroke != null }
            assertEquals(ownRing.stroke, madeRing.stroke, "planned orbit ${shape.word} ring")
            assertEquals(null, madeRing.fill, "planned orbit ${shape.word} ring has no fill")
            assertEquals(1.0, madeRing.box.aspect, "planned orbit ${shape.word} ring is a true circle")
            assertEquals(1.0, made.hero!!.box.aspect, "planned orbit ${shape.word} keeps its picture window square")
            assertEquals(own.hero!!.mask, made.hero.mask, "planned orbit ${shape.word} window")
            val window = edges(frame.box(made.hero.box), frame.width, frame.height)
            val ring = edges(frame.box(madeRing.box), frame.width, frame.height)
            assertEquals((window[0] + window[2]) / 2, (ring[0] + ring[2]) / 2, 1e-3, "planned orbit ${shape.word} ring center, across")
            assertEquals((window[1] + window[3]) / 2, (ring[1] + ring[3]) / 2, 1e-3, "planned orbit ${shape.word} ring center, down")
            assertTrue(ring[2] - ring[0] > window[2] - window[0], "planned orbit ${shape.word} ring is wider than the window")
            assertTrue(abs((ring[2] - ring[0]) - (edges(frame.box(ownRing.box), frame.width, frame.height).let { it[2] - it[0] })) <= HERO_TOLERANCE, "planned orbit ${shape.word} ring width")
        }
    }

    @Test
    fun `the orbit plans draw the disc in the corner as a circle, as the built-in does, on every shape that has one`() {
        for (shape in planShapes) {
            val own = shapeOf(shape, family("orbit")).shapes.firstOrNull { it.slot == "orbit-disc" }
            val made = shapeOf(shape, made("orbit")).shapes.firstOrNull { it.stroke == null }
            assertEquals(own == null, made == null, "orbit ${shape.word} disc")
            if (made != null) {
                assertEquals(1.0, made.box.aspect, "planned orbit ${shape.word} disc is a true circle")
                assertEquals(own!!.fill, made.fill, "planned orbit ${shape.word} disc color")
            }
        }
    }

    @Test
    fun `the full-bleed plans lose the gradient fade of the color panel in every shape`() {
        for (shape in planShapes) {
            assertTrue(
                shapeOf(shape, family("fullbleed")).shapes.any { it.fill?.gradient != null },
                "built-in full-bleed ${shape.word} has a gradient"
            )
            assertTrue(
                shapeOf(shape, made("fullbleed")).shapes.none { it.fill?.gradient != null },
                "planned full-bleed ${shape.word} has a gradient"
            )
        }
    }

    @Test
    fun `the diagonal plans lose the free polygon of the slanted panel on the square and the landscape`() {
        for (shape in listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE)) {
            assertTrue(
                shapeOf(shape, family("diagonal")).shapes.any { it.shape == ShapeKind.POLYGON },
                "built-in diagonal ${shape.word} has a polygon"
            )
            assertTrue(
                shapeOf(shape, made("diagonal")).shapes.none { it.shape == ShapeKind.POLYGON },
                "planned diagonal ${shape.word} has a polygon"
            )
        }
    }

    @Test
    fun `every plan loses the eyebrow color of its family in every shape, because a plan sets the words' color from what they sit on`() {
        for (id in planFamilyIds) for (shape in planShapes) {
            val own = slot(shapeOf(shape, family(id)), "eyebrow").style.color
            val made = slot(shapeOf(shape, made(id)), "eyebrow").style.color
            assertNotEquals(made, own, "$id ${shape.word} eyebrow is $made, as in the built-in")
        }
    }

    @Test
    fun `the wide and strip layouts of each plan are the family's own`() {
        for (id in planFamilyIds) for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP)) {
            assertOwnWithPicture(
                family(id).layouts.getValue(shape),
                made(id).layouts.getValue(shape),
                "$id ${shape.word}"
            )
        }
    }
}
