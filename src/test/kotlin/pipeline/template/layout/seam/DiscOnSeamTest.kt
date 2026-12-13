package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.geom.Ellipse2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The disc on the seam: where it stays, how far it slides, what it keeps off, and when it is not a disc at all. */
class DiscOnSeamTest {
    private val frame = allFrames.first { it.first.id == "social-square" }.second
    private val hero = windows.first { it.first == "photo right" }.second
    private val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, discOnSeam = true)
    private val lines = seamLines(seam, hero, frame)
    private val line = lines.first()
    private val font = FontRef("Outfit", 700)
    private val size = 0.18 * frame.u

    private fun centerOf(layer: Layer) = Vec(layer.x + layer.width / 2, layer.y + layer.height / 2)

    private fun boxAround(center: Vec, side: Double) = Box(center.x - side / 2, center.y - side / 2, side, side)

    private fun button(center: Vec, diameter: Double = size) = Layer.Cta(
        id = "cta",
        name = "Button",
        slot = "cta",
        x = center.x - diameter / 2,
        y = center.y - diameter / 2,
        width = diameter,
        height = diameter,
        text = "Find a store",
        font = font,
        fontSize = 28.0,
        textColor = "brand:surface",
        paddingX = 10.0,
        paddingY = 10.0
    )

    private fun text(box: Box) = Layer.Text(
        id = "headline",
        name = "Headline",
        slot = "headline",
        x = box.x,
        y = box.y,
        width = box.width,
        height = box.height,
        text = "Good mornings",
        font = font,
        fontSize = 40.0,
        color = "brand:surface"
    )

    private fun logo(box: Box) = Layer.Logo(
        id = "logo",
        name = "Logo",
        slot = "logo",
        x = box.x,
        y = box.y,
        width = box.width,
        height = box.height
    )

    private fun badge(box: Box) = Layer.Badge(
        id = "badge",
        name = "Badge",
        slot = "badge",
        x = box.x,
        y = box.y,
        width = box.width,
        height = box.height,
        shape = BadgeShape.CIRCLE,
        lines = listOf("New"),
        font = font,
        fontSize = 20.0,
        textColor = "brand:surface",
        fill = Fill.Solid("brand:accent")
    )

    /** The seam's position along the edge at which a point [at] of the seam lies. */
    private fun alongOf(at: Vec): Double = ((at - line.edge.start) dot line.edge.direction) / line.edge.length

    /** How far [center] lies from the seam point at the same position along the edge. */
    private fun offSeam(center: Vec): Double {
        val at = line.point(alongOf(center))

        return hypot(center.x - at.x, center.y - at.y)
    }

    private fun meets(center: Vec, diameter: Double, box: Box): Boolean {
        val room = CLEARANCE * frame.u
        val reach = diameter / 2 + room
        val grown = Ellipse2D.Double(center.x - reach, center.y - reach, 2 * reach, 2 * reach)

        return grown.intersects(box.x, box.y, box.width, box.height)
    }

    @Test
    fun `a disc that meets nothing stays where its stack put it on the seam`() {
        val where = line.point(0.5)
        val layers = mutableListOf<Layer>(button(where))

        assertEquals(DiscPlace.ON_SEAM, discOnSeam(layers, seam, lines, frame, null))
        assertEquals(where.x, centerOf(layers.single()).x, 1e-9)
        assertEquals(where.y, centerOf(layers.single()).y, 1e-9)
    }

    @Test
    fun `a disc that is off the seam is set on it at the same place along the seam`() {
        val where = line.point(0.4)
        val off = where + line.edge.normal * 90.0
        val layers = mutableListOf<Layer>(button(off))

        assertEquals(DiscPlace.ON_SEAM, discOnSeam(layers, seam, lines, frame, null))
        assertEquals(where.x, centerOf(layers.single()).x, 1e-9)
        assertEquals(where.y, centerOf(layers.single()).y, 1e-9)
    }

    @Test
    fun `a disc slides along the seam off the product, the words, the logo and the badge`() {
        val middle = line.point(0.5)
        val product = boxAround(middle, 300.0)
        val after = line.point(0.74)
        val blockers = listOf<(Box) -> Layer>({ text(it) }, { logo(it) }, { badge(it) })

        val alone = mutableListOf<Layer>(button(middle))
        assertEquals(DiscPlace.SLID, discOnSeam(alone, seam, lines, frame, product))
        val first = centerOf(alone.single())
        assertTrue(abs(alongOf(first) - 0.74) < 1e-6, "the nearer free place is a quarter on, the later side first: ${alongOf(first)}")
        assertTrue(offSeam(first) < 0.5, "the center lies on the seam")
        assertTrue(!meets(first, size, product), "the disc keeps off the product")

        for (blocker in blockers) {
            val block = boxAround(after, 200.0)
            val layers = mutableListOf(button(middle), blocker(block))
            assertEquals(DiscPlace.SLID, discOnSeam(layers, seam, lines, frame, product))

            val center = centerOf(layers.first())
            val along = alongOf(center)
            val steps = (along - 0.5) / DISC_T_STEP
            assertTrue(along in DISC_T_MIN..DISC_T_MAX, "a place inside the seam's range: $along")
            assertTrue(abs(steps - Math.round(steps)) < 1e-6, "in steps of DISC_T_STEP")
            assertTrue(along < 0.5, "the later side is blocked, so the earlier one is taken: $along")
            assertTrue(offSeam(center) < 0.5, "the center lies on the seam")
            assertTrue(!meets(center, size, product) && !meets(center, size, block), "${layers.last().id}: the disc keeps off")
        }
    }

    @Test
    fun `a disc keeps half its diameter from the badge and the logo, and a badge beside the seam's top end sends it further along`() {
        val start = 0.2
        val where = line.point(start)
        val room = CLEARANCE * frame.u
        val side = 90.0

        for (round in listOf<(Box) -> Layer>({ badge(it) }, { logo(it) })) {
            // Just clear of the disc by the clearance, on the earlier side along the seam, where only the new rule sees it.
            val beside = where - line.edge.direction * (size / 2 + room + 8.0 + side / 2)
            val box = boxAround(beside, side)
            val label = round(box).id
            assertTrue(!meets(where, size, box), "$label: the clearance alone would let the disc stay")

            val layers = mutableListOf(button(where), round(box))
            assertEquals(DiscPlace.SLID, discOnSeam(layers, seam, lines, frame, null), label)
            val center = centerOf(layers.first())
            assertTrue(alongOf(center) > start + 1e-6, "$label: a place further along the seam: ${alongOf(center)}")
            assertTrue(offSeam(center) < 0.5, "$label: the center lies on the seam")
            val gap = hypot(
                maxOf(box.x - center.x, 0.0, center.x - (box.x + box.width)),
                maxOf(box.y - center.y, 0.0, center.y - (box.y + box.height))
            ) - size / 2
            assertTrue(gap >= DISC_KEEP_FROM_ROUND_THINGS * size - 1e-6, "$label: ${gap} px away, wanted ${DISC_KEEP_FROM_ROUND_THINGS * size}")

            // The control: the same disc beside a box of text, which only the clearance rule governs, stays.
            val text = mutableListOf(button(where), text(box))
            assertEquals(DiscPlace.ON_SEAM, discOnSeam(text, seam, lines, frame, null), "$label: a text box beside it does not move it")
        }
    }

    @Test
    fun `a disc over DISC_MAX_SIZE of the short side is too large and one under DISC_MIN_PX is too small, and neither moves`() {
        val where = line.point(0.5)
        val off = where + line.edge.normal * 40.0

        for ((diameter, place) in listOf(
            DISC_MAX_SIZE * frame.u * 1.05 to DiscPlace.TOO_LARGE,
            DISC_MIN_PX - 1.0 to DiscPlace.TOO_SMALL,
            DISC_MAX_SIZE * frame.u to DiscPlace.ON_SEAM,
            DISC_MIN_PX to DiscPlace.ON_SEAM
        )) {
            val layers = mutableListOf<Layer>(button(off, diameter))
            val before = layers.toList()

            assertEquals(place, discOnSeam(layers, seam, lines, frame, null), "diameter $diameter")

            if (place == DiscPlace.ON_SEAM)
                assertNotEquals(before, layers, "diameter $diameter is a disc and is set on the seam")
            else
                assertEquals(before, layers, "diameter $diameter does not move")
        }
    }

    @Test
    fun `with no room the disc has no room and does not move`() {
        val layers = mutableListOf<Layer>(button(line.point(0.5)))
        val before = layers.toList()
        val everything = Box(0.0, 0.0, frame.width, frame.height)

        assertEquals(DiscPlace.NO_ROOM, discOnSeam(layers, seam, lines, frame, everything))
        assertEquals(before, layers)
    }

    @Test
    fun `a seam that asks for no disc, and a layout with no seam line or no button, leave the layers alone`() {
        val layers = mutableListOf<Layer>(button(line.point(0.5) + line.edge.normal * 70.0))
        val before = layers.toList()

        assertEquals(DiscPlace.NOT_ASKED, discOnSeam(layers, seam.copy(discOnSeam = false), lines, frame, null))
        assertEquals(DiscPlace.NOT_ASKED, discOnSeam(layers, null, lines, frame, null))
        assertEquals(DiscPlace.NO_ROOM, discOnSeam(layers, seam, emptyList(), frame, null))
        assertEquals(DiscPlace.NO_ROOM, discOnSeam(mutableListOf(), seam, lines, frame, null))
        assertEquals(before, layers)
    }
}
