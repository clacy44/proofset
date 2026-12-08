package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HeroShapeTest {
    private val all = AspectRatio.entries.toSet()

    @Test
    fun `with only the square available every window gets it`() {
        listOf(0.2, 0.56, 1.0, 3.6, 8.1).forEach { assertEquals(AspectRatio.SQUARE, heroShapeFor(it, setOf(AspectRatio.SQUARE))) }
    }

    @Test
    fun `each window takes the nearest of the three shapes`() {
        assertEquals(AspectRatio.LANDSCAPE, heroShapeFor(3.6, all)) // the Diagonal leaderboard window of 327 x 90
        assertEquals(AspectRatio.PORTRAIT, heroShapeFor(0.56, all)) // the Full-bleed story
        assertEquals(AspectRatio.SQUARE, heroShapeFor(1.0, all))
        assertEquals(AspectRatio.PORTRAIT, heroShapeFor(0.1, all))
        assertEquals(AspectRatio.LANDSCAPE, heroShapeFor(10.0, all))
    }

    @Test
    fun `distance is on a logarithmic scale, so the square wins between its neighbors' geometric means`() {
        // 9:16 is 0.5625 and 16:9 is 1.7778; the square is nearer to a window of 0.8 and of 1.25 than either of them.
        assertEquals(
        AspectRatio.SQUARE,
        heroShapeFor(0.8, all)
    )
        assertEquals(AspectRatio.SQUARE, heroShapeFor(1.25, all))
        assertEquals(AspectRatio.PORTRAIT, heroShapeFor(0.7, all))
        assertEquals(AspectRatio.LANDSCAPE, heroShapeFor(1.4, all))
    }

    @Test
    fun `only the shapes that are available are considered`() {
        assertEquals(AspectRatio.SQUARE, heroShapeFor(3.6, setOf(AspectRatio.SQUARE, AspectRatio.PORTRAIT)))
        assertEquals(AspectRatio.PORTRAIT, heroShapeFor(3.6, setOf(AspectRatio.PORTRAIT)))
    }

    @Test
    fun `a tie goes to the square`() {
        // The window whose logarithm is half way between the square's and the landscape's, with the portrait out of the
        // way.
        val middle = sqrt(16.0 / 9.0)
        assertEquals(AspectRatio.SQUARE, heroShapeFor(middle, setOf(AspectRatio.LANDSCAPE, AspectRatio.SQUARE)))
    }

    private val defaultFormats = builtInFormats().filter { it.inDefaultSet }

    @Test
    fun `a template whose windows all take one shape needs that one shape for every format`() {
        val orbit = builtInTemplate("orbit")!!
        // Precondition, read from the template's own windows: every default format's window is nearest the square.
        assertEquals(
            setOf(AspectRatio.SQUARE),
            defaultFormats.map { heroShapeFor(heroWindowAspect(orbit, it)!!, all) }.toSet()
        )
        assertEquals(setOf(AspectRatio.SQUARE), heroShapesNeeded(orbit, defaultFormats, all))
    }

    @Test
    fun `a template and format list whose windows span the shapes need all three, in the order the formats first use them`() {
        val diagonal = builtInTemplate("diagonal")!!
        val needed = heroShapesNeeded(diagonal, defaultFormats, all)
        assertEquals(all, needed)
        assertEquals(defaultFormats.map { heroShapeForFormat(diagonal, it, all) }.distinct(), needed.toList())
    }

    @Test
    fun `no formats need no shapes, and no available shape needs none`() {
        assertEquals(emptySet(), heroShapesNeeded(builtInTemplate("diagonal")!!, emptyList(), all))
        assertEquals(emptySet(), heroShapesNeeded(builtInTemplate("diagonal")!!, defaultFormats, emptySet()))
    }

    @Test
    fun `a format takes the shape nearest its window, only the one available in single mode, and nothing is chosen from no shapes`() {
        val diagonal = builtInTemplate("diagonal")!!
        defaultFormats.forEach { format ->
            assertEquals(
                heroShapeFor(heroWindowAspect(diagonal, format)!!, all),
                heroShapeForFormat(diagonal, format, all),
                format.id
            )
            assertEquals(AspectRatio.SQUARE, heroShapeForFormat(diagonal, format, setOf(AspectRatio.SQUARE)), format.id)
        }
        assertFailsWith<IllegalArgumentException> { heroShapeForFormat(diagonal, defaultFormats.first(), emptySet()) }
    }
}
