package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.format.AspectClass
import kotlin.test.Test
import kotlin.test.assertEquals

/** How the scores of the sizes of one design combine into its richness. */
class PlanRichnessTest {
    private fun sizeOf(value: Double) = SizeRichness(RichnessTerm.entries.associateWith { value })

    @Test
    fun `a design with every size whole scores one`() {
        val sizes = AspectClass.entries.map { it to sizeOf(1.0) }

        assertEquals(1.0, richnessOfSizes(sizes).richness, 1e-9)
    }

    @Test
    fun `one class at zero halves the score of a design whose other classes are whole`() {
        val sizes = AspectClass.entries.filter { it != AspectClass.STRIP }.map { it to sizeOf(1.0) } + (AspectClass.STRIP to UNBUILT_SIZE)

        val result = richnessOfSizes(sizes)

        // The mean of seven sizes with one at zero is 6/7; the weakest class is 0.
        assertEquals(0.5 * 6.0 / 7.0, result.richness, 1e-3)
        assertEquals(0.0, result.classes.getValue(AspectClass.STRIP))
        assertEquals(1.0, result.classes.getValue(AspectClass.SQUARE), 1e-9)
    }

    @Test
    fun `a class is the mean of its sizes, and the score is rounded to three decimals`() {
        val sizes = listOf(AspectClass.SQUARE to sizeOf(0.3), AspectClass.SQUARE to sizeOf(0.6), AspectClass.TALL to sizeOf(0.5))

        val result = richnessOfSizes(sizes)

        assertEquals(0.45, result.classes.getValue(AspectClass.SQUARE), 1e-9)
        assertEquals(listOf(AspectClass.TALL, AspectClass.SQUARE), result.classes.keys.toList())
        // mean of the three sizes 0.4666..., weakest class 0.45: 0.5 * 0.46666 + 0.5 * 0.45 = 0.45833
        assertEquals(0.458, result.richness)
        assertEquals(0.4666666, result.terms.getValue(RichnessTerm.KINDS), 1e-6)
    }

    @Test
    fun `no sizes score nothing`() {
        val result = richnessOfSizes(emptyList())

        assertEquals(0.0, result.richness)
        assertEquals(emptyMap(), result.classes)
    }
}
