package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The guard that keeps a filled plan only when it is no worse than the plan as it was (FillGuard.kt). */
class FillGuardTest {
    private val skyscraperCover = AspectClass.SKYSCRAPER to Kind.COVER
    private val squareCover = AspectClass.SQUARE to Kind.COVER
    private val wideWords = AspectClass.WIDE to Kind.WORDS_GROUND
    private val kept = setOf("story left out eyebrow")
    private val lost = setOf("story left out eyebrow", "social-square left out subheadline")

    private fun noWorse(
        directed: Boolean,
        before: Set<Pair<AspectClass, Kind>>,
        after: Set<Pair<AspectClass, Kind>>,
        leftOutBefore: Set<String>,
        leftOutAfter: Set<String>
    ): Boolean = fillIsNoWorse(directed, { before }, after, { leftOutBefore }, leftOutAfter)

    @Test
    fun `a filled plan that leaves out a line the plan kept is worse`() {
        assertFalse(noWorse(directed = false, before = emptySet(), after = emptySet(), leftOutBefore = kept, leftOutAfter = lost))
        assertTrue(noWorse(directed = false, before = emptySet(), after = emptySet(), leftOutBefore = lost, leftOutAfter = kept))
    }

    @Test
    fun `a directed plan whose cover is lifted may leave out the lines its window has no room for`() {
        val covers = setOf(skyscraperCover, squareCover, wideWords)

        assertTrue(noWorse(directed = true, before = covers, after = setOf(wideWords), leftOutBefore = kept, leftOutAfter = lost))
    }

    @Test
    fun `the same fill of a plan with no direction is worse`() {
        val covers = setOf(skyscraperCover, squareCover, wideWords)

        assertFalse(noWorse(directed = false, before = covers, after = setOf(wideWords), leftOutBefore = kept, leftOutAfter = lost))
    }

    @Test
    fun `a directed plan that lifts no cover is worse when it leaves out a line the plan kept`() {
        assertFalse(noWorse(directed = true, before = setOf(wideWords), after = setOf(wideWords), leftOutBefore = kept, leftOutAfter = lost))
        assertFalse(noWorse(directed = true, before = setOf(squareCover), after = setOf(squareCover), leftOutBefore = kept, leftOutAfter = lost))
    }

    @Test
    fun `a kind of finding the plan did not have is worse, whatever cover is lifted`() {
        assertFalse(noWorse(directed = true, before = setOf(skyscraperCover), after = setOf(wideWords), leftOutBefore = kept, leftOutAfter = kept))
    }

    @Test
    fun `the plan as it was is not read when the filled plan finds nothing and leaves out nothing`() {
        val read = { error("read") }

        assertTrue(fillIsNoWorse(directed = true, before = { read() }, after = emptySet(), leftOutBefore = { read() }, leftOutAfter = emptySet()))
    }
}
