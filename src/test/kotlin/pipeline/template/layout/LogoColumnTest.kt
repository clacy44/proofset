package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A column beside a logo: under a logo at its head, above a logo at its foot, never outside the room it has. */
class LogoColumnTest {
    private val gap = 27.0

    @Test
    fun `a column that overlaps a logo standing at its foot ends the gap above the logo`() {
        val column = Box(90.0, 333.6, 900.0, 1106.4)
        val logo = Box(64.8, 1395.8, 302.4, 75.4)

        // The old rule: the column starts under the logo, which leaves no height under a logo at the column's foot, so there was no box.
        val under = column.y + column.height - (logo.y + logo.height + gap)
        assertTrue(under <= 0.0, "positive control: under the logo the column has ${under} px")

        val above = assertNotNull(columnClearOfLogo(column, logo, gap))
        assertEquals(column.y, above.y, 0.0)
        assertEquals(logo.y - gap, above.y + above.height, 1e-9)
        assertEquals(column.width, above.width, 0.0)
    }

    @Test
    fun `a logo at the head leaves the part under it, and a logo with no room on either side leaves none`() {
        val column = Box(90.0, 100.0, 900.0, 1000.0)
        val head = Box(64.8, 40.0, 302.4, 75.4)
        val under = assertNotNull(columnClearOfLogo(column, head, gap))

        assertEquals(head.y + head.height + gap, under.y, 1e-9)
        assertEquals(column.y + column.height, under.y + under.height, 1e-9)

        assertNull(columnClearOfLogo(Box(90.0, 100.0, 900.0, 40.0), Box(64.8, 100.0, 302.4, 75.4), gap))
    }
}
