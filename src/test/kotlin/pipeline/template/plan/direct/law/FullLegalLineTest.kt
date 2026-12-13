package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.fit.directedAnswerOf
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where the words of a full photograph stand on the solid half of a scrim at the head of the frame (the photograph at the bottom of an upright class), the legal line follows the
 * button on that ground, as the window layout of the same class has it, and not the first row of the frame above the eyebrow, where mirroring the canonical rows had put it. A class whose
 * ground is at the side keeps its legal line at the foot of the column.
 */
class FullLegalLineTest {
    private val answer = directedAnswerOf("/photo-led/full-frame-tide.json")

    private fun layoutsFor(kind: PictureKind) =
        expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, kind)).plan.layouts

    private fun ShapeLayout.solidEnd(): Int {
        val scrim = panels.first { it.shape == PanelShape.FADE_FROM_TOP }

        return scrim.area.y + scrim.area.h / 2
    }

    @Test
    fun `the legal line of an upright full photograph stands under the words on the solid ground, and the window layout of the class has it there too`() {
        val full = layoutsFor(PictureKind.SCENE)
        val window = layoutsFor(PictureKind.PACK_SHOT)

        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.PORTRAIT)) {
            val layout = checkNotNull(full[shape])
            val words = layout.text.area
            val legal = layout.legal.area

            assertEquals(Area(0, 0, GRID, GRID), layout.picture?.area, "${shape.name}: a photograph over the whole artboard")
            assertTrue(legal.y >= words.y + words.h, "${shape.name}: the legal line $legal follows the words $words")
            assertTrue(legal.y + legal.h <= layout.solidEnd(), "${shape.name}: and stays on the solid ground, which ends at row ${layout.solidEnd()}")

            val windowed = checkNotNull(window[shape])

            assertTrue(windowed.legal.area.y >= windowed.text.area.y + windowed.text.area.h, "control, ${shape.name}: the window layout draws the legal line under the words: ${windowed.legal.area}")
        }
    }

    @Test
    fun `a full photograph with its ground at the side keeps the legal line at the foot of the column`() {
        val full = layoutsFor(PictureKind.SCENE)

        for (shape in listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE))
            assertEquals(GRID - 1, checkNotNull(full[shape]).legal.area.y, "${shape.name}: the legal line is in the last row")
    }
}
