package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The setting that keeps recorded casts as recorded: on, one cell of a cut-out campaign is toned; off, none. */
class LayoutTonedBackdropTest {
    private val cells = listOf(Style.MINIMAL, Style.ORGANIC, Style.GEOMETRIC).map { CandidateCell(it, DirectionCell(ground = GroundClass.LIGHT)) }

    private fun toned(on: Boolean) = backdropCells(cells, PictureKind.PRODUCT, on, { Density.BALANCED }, setOf(Role.SURFACE)).count { it.cell.tone != null }

    @Test
    fun `with the setting on one cell is toned and with it off none is`() {
        assertEquals(1, toned(true))
        assertEquals(0, toned(false))
    }

    @Test
    fun `the setting is on unless its value is off, in any case`() {
        assertTrue(tonedBackdropOn(null) && tonedBackdropOn("") && tonedBackdropOn("on") && tonedBackdropOn("yes"))
        assertFalse(tonedBackdropOn("off") || tonedBackdropOn(" OFF "))
    }
}
