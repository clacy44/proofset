package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val onTheRight = Place(0.6, 0.0, 1.0, 1.0)

private val base = Arrangement(onTheRight, 0.2, 0.5)

private val everySize = builtInFormats().map { it.id }

/** When two designs stand for one arrangement, size by size and across the seventeen. */
class ArrangementLikenessTest {
    @Test
    fun `a design against itself shares every size it has, and the distance is nothing`() {
        val prints = printsOf(base)

        assertEquals(17, prints.size, "positive control: the design has a print at each of the 17 sizes")
        assertEquals(everySize, sharedSizes(prints, prints))
        assertTrue(isSameArrangement(prints, prints))
        assertEquals(0.0, arrangementDistance(prints, prints), 0.0)
    }

    @Test
    fun `a copy with only the ground color and the devices changed is the same arrangement at every size`() {
        val copy = printsOf(Arrangement(onTheRight, 0.2, 0.5, ground = "#101820", riders = true))

        assertEquals(everySize, sharedSizes(printsOf(base), copy))
        assertTrue(isSameArrangement(printsOf(base), copy))
    }

    @Test
    fun `the photograph on the other edge is a different arrangement at every size, and the same edge is not`() {
        val above = Arrangement(Place(0.0, 0.0, 1.0, 0.4), 0.5, 0.5)
        val below = Arrangement(Place(0.0, 0.6, 1.0, 1.0), 0.5, 0.5)

        assertEquals(emptyList(), sharedSizes(printsOf(above), printsOf(below)))
        assertFalse(isSameArrangement(printsOf(above), printsOf(below)))
        assertEquals(1.0, arrangementDistance(printsOf(above), printsOf(below)), 0.0)
        assertEquals(everySize, sharedSizes(printsOf(above), printsOf(Arrangement(Place(0.0, 0.0, 1.0, 0.4), 0.5, 0.5))), "positive control: the same edge")
    }

    @Test
    fun `a share sixteen hundredths of the frame apart is a different arrangement and fifteen hundredths apart is the same`() {
        val narrow = printOf(base)
        val apart = printOf(Arrangement(Place(0.44, 0.0, 1.0, 1.0), 0.2, 0.5))
        val near = printOf(Arrangement(Place(0.45, 0.0, 1.0, 1.0), 0.2, 0.5))

        assertEquals(PhotoEdge.END, apart.edge, "the edge, the words and the headline are the same")
        assertFalse(sameAt(narrow, apart), "0.56 against 0.40")
        assertTrue(sameAt(narrow, near), "positive control: 0.55 against 0.40")
        assertEquals(emptyList(), sharedSizes(printsOf(base), printsOf(Arrangement(Place(0.44, 0.0, 1.0, 1.0), 0.2, 0.5))))
    }

    @Test
    fun `the middle of the words twenty-one hundredths of the frame apart is a different arrangement and twenty hundredths apart is the same`() {
        val apart = printOf(Arrangement(onTheRight, 0.41, 0.5))
        val near = printOf(Arrangement(onTheRight, 0.4, 0.5))

        assertEquals(PhotoEdge.END, apart.edge, "the photograph, its share and the headline are the same")
        assertFalse(sameAt(printOf(base), apart), "0.41 against 0.20")
        assertTrue(sameAt(printOf(base), near), "positive control: 0.40 against 0.20")
        assertFalse(isSameArrangement(printsOf(base), printsOf(Arrangement(onTheRight, 0.41, 0.5))))
        assertFalse(sameAt(printOf(base), printOf(Arrangement(onTheRight, 0.2, 0.71))), "the other axis")
    }

    @Test
    fun `a headline on the photograph against a headline on the ground is a different arrangement, and two on the photograph are the same`() {
        val onGround = printOf(base)
        val onPhoto = onGround.copy(overPhoto = true)

        assertFalse(sameAt(onGround, onPhoto), "nothing else differs between the two prints")
        assertTrue(sameAt(onPhoto, onPhoto.copy()), "positive control: both on the photograph")
        assertTrue(sameAt(onGround, onGround.copy()), "positive control: both on the ground")
        assertTrue(printOf(Arrangement(Place(0.2, 0.0, 1.0, 1.0), 0.4, 0.5)).overPhoto, "a document whose headline lies on the photograph says so")
        assertFalse(onGround.overPhoto)
    }

    @Test
    fun `a turned headline alone is the same arrangement at every size`() {
        val turned = printsOf(Arrangement(onTheRight, 0.2, 0.5, headlineAngle = 12.0))

        assertTrue(turned.values.all { it.turned }, "positive control: the headline is turned at every size")
        assertTrue(printsOf(base).values.none { it.turned }, "positive control: the other is level")
        assertEquals(everySize, sharedSizes(printsOf(base), turned))
        assertTrue(isSameArrangement(printsOf(base), turned))
        assertFalse(isSameArrangement(printsOf(Arrangement(onTheRight, 0.41, 0.5)), turned), "positive control: turned and moved words differ")
    }

    @Test
    fun `nine shared sizes make the same arrangement and eight do not, and a size only one design has is not compared`() {
        val prints = printsOf(base)
        val moved = prints.entries.mapIndexed { index, (size, print) -> size to if (index < 8) print else print.copy(edge = PhotoEdge.START) }.toMap()
        val ninth = prints.entries.mapIndexed { index, (size, print) -> size to if (index < 9) print else print.copy(edge = PhotoEdge.START) }.toMap()

        assertEquals(8, sharedSizes(prints, moved).size)
        assertFalse(isSameArrangement(prints, moved))
        assertEquals(9, sharedSizes(prints, ninth).size)
        assertTrue(isSameArrangement(prints, ninth))
        assertEquals(1.0 - 9.0 / 17, arrangementDistance(prints, ninth), 0.0001)
        assertEquals(8, sharedSizes(prints.entries.take(8).associate { it.toPair() }, prints).size, "sizes the first lacks are not counted")
        assertEquals(1.0, arrangementDistance(prints, emptyMap()), 0.0, "no size in common shares nothing")
    }
}
