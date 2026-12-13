package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.fit.pepperBlackout
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The window law of a full photograph whose scene shows a located product (fullWindowLayout): in each of the five classes the
 * photograph is a window beside the words and not the whole artboard, there is no panel, the tone of the direction is kept, a square
 * whose photograph is on top is set at the side, and the pack shot's own layout is as it was.
 */
class FullWindowLawTest {
    private val direction = pepperBlackout().direction

    private fun windowIn(shape: AspectClass, tone: PictureTone = PictureTone.NONE, edit: (ArtDirection) -> ArtDirection = { it }): ShapeLayout {
        val toned = direction.copy(photo = direction.photo.copy(tone = tone))

        return fullWindowLayout(shape, resolveSystem(edit(toned), mutableListOf()), mutableListOf())
    }

    @Test
    fun `each class sets the photograph in a window that is not the whole artboard, with no panel`() {
        for (shape in planShapes) {
            val layout = windowIn(shape)
            val area = checkNotNull(layout.picture).area

            assertTrue(area.w < GRID || area.h < GRID, "$shape: $area")
            assertTrue(area.w * area.h < GRID * GRID, "$shape: the window is smaller than the artboard")
            assertEquals(emptyList(), layout.panels, "$shape")
        }
    }

    @Test
    fun `the tone of the direction is kept, tinted or none`() {
        for (tone in listOf(PictureTone.NONE, PictureTone.TINTED))
            for (shape in planShapes)
                assertEquals(tone, checkNotNull(windowIn(shape, tone).picture).tone, "$shape $tone")
    }

    @Test
    fun `a square with the photograph on top is set at the side, at the end the direction names`() {
        for (end in LineEnd.entries) {
            val layout = windowIn(AspectClass.SQUARE) { it.copy(photo = it.photo.copy(square = SquareSide.TOP, end = end)) }
            val area = checkNotNull(layout.picture).area

            assertEquals(GRID, area.h, "the window reaches the whole height: $area")
            assertNotEquals(GRID, area.w, "and is a part of the width: $area")

            if (end == LineEnd.START)
                assertEquals(0, area.x, "start: $area")
            else
                assertEquals(GRID, area.x + area.w, "end: $area")
        }
    }

    @Test
    fun `the pack shot's own layout keeps its note, its window and no tone, whatever the direction's tone is`() {
        val tinted = direction.copy(photo = direction.photo.copy(tone = PictureTone.TINTED))
        val notes = mutableListOf<LawNote>()
        val resolved = resolveSystem(tinted, mutableListOf()).forPicture(PictureKind.PACK_SHOT)
        val layout = fullLayoutOf(AspectClass.SQUARE, resolved, notes)

        assertEquals(PictureTone.NONE, checkNotNull(layout.picture).tone)
        assertEquals(emptyList(), layout.panels)
        assertTrue(
            notes.any { it.sentence == "The square sets the photograph in a window beside the words: it is the product itself, so the words never lie on it." },
            notes.map { it.sentence }.toString()
        )
    }

    @Test
    fun `the window writes its own note`() {
        val notes = mutableListOf<LawNote>()

        fullWindowLayout(AspectClass.TALL, resolveSystem(direction, mutableListOf()), notes)

        assertTrue(notes.any { it.sentence == "The tall sets the photograph in a window beside the words, so that the product stands clear of them." }, notes.map { it.sentence }.toString())
    }
}
