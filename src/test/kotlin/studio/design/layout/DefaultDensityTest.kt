package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The richest density each style allows when a request names none, and the density a request that names one keeps for all of them. */
class DefaultDensityTest {
    private val light = setOf(Role.SURFACE)

    @Test
    fun `three candidates of three styles are asked in the richest density their own style allows`() {
        val cells = cellsFor(3, null, null, 0, emptySet(), light)
        val styles = cells.map { it.style }

        assertEquals(3, styles.toSet().size, "positive control: the three candidates are of three styles")
        assertTrue(styles.any { it == Style.MINIMAL } || styles.any { it == Style.EDITORIAL }, styles.toString())

        for (style in Style.entries)
            assertEquals(
                if (style == Style.MINIMAL || style == Style.PHOTO_LED) Density.BALANCED else Density.RICH,
                densityAskedOf(null, style, defaulted = true),
                style.name
            )
    }

    @Test
    fun `a named density is kept for every style, and with the default off a candidate is asked in none`() {
        for (style in Style.entries) {
            assertEquals(Density.QUIET, densityAskedOf(Density.QUIET, style, defaulted = true), style.name)
            assertEquals(Density.BALANCED, densityAskedOf(Density.BALANCED, style, defaulted = false), style.name)
            assertEquals(null, densityAskedOf(null, style, defaulted = false), style.name)
        }

        assertTrue(defaultDensityOn(null) && defaultDensityOn("") && defaultDensityOn("on") && !defaultDensityOn(" OFF "))
    }

    @Test
    fun `the cells of a request with no density are not shut out of a style by the default`() {
        val styles = (0..5).flatMap { round -> cellsFor(3, null, null, round, emptySet(), light).map { it.style } }.toSet()

        assertEquals(Style.entries.toSet(), styles, "every style is cast in some round, minimal and photoLed included")
    }
}
