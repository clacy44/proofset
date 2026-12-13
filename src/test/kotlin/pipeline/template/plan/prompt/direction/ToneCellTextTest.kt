package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.cellProblems
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The words the model is told for a cell with a toned backdrop, and the sentence the studio repairs a direction that misses it with. */
class ToneCellTextTest {
    @Test
    fun `a cell with a tone prints its line and a cell with none prints no line`() {
        val mono = cellPhrases(DirectionCell(tone = PictureTone.MONO)).single()
        val deep = cellPhrases(DirectionCell(tone = PictureTone.DEEP)).single()

        assertEquals("tone", mono.axis)
        assertEquals("photo.tone \"mono\": the backdrop is black and white, and the cut-out product stays in its colors on top", mono.phrase)
        assertEquals("photo.tone \"deep\": the backdrop is black and white, darker and stronger in contrast, and the cut-out product stays in its colors on top", deep.phrase)
        assertTrue(cellPhrases(DirectionCell()).none { it.axis == "tone" })
    }

    @Test
    fun `a direction that misses the tone of its cell is told in one sentence, and a cell with no tone asks nothing of it`() {
        val plain = ArtDirection()

        assertEquals(listOf("tone: this candidate's cell asks for photo.tone \"mono\"; the direction has \"none\""), cellProblems(plain, DirectionCell(tone = PictureTone.MONO)))
        assertEquals(emptyList(), cellProblems(ArtDirection(photo = PhotoDirection(tone = PictureTone.MONO)), DirectionCell(tone = PictureTone.MONO)))
        assertEquals(emptyList(), cellProblems(plain, DirectionCell()))
    }

    @Test
    fun `only the toned candidate is told in one sentence that its backdrop is toned as its cell says and the cut-out product stays in color`() {
        val sentence = "The backdrop of this candidate is toned as its cell says, so write photo.tone as the cell names it: the studio tones only the backdrop, and the cut-out product stays in its colors on top."
        val toned = directionUserPrompt(directionBrief(cell = goldenCell.copy(tone = PictureTone.DEEP)))

        assertEquals(1, Regex(Regex.escape(sentence)).findAll(toned).count())
        assertTrue("The tone is read from photo.tone." in toned)
        assertTrue(sentence !in directionUserPrompt(directionBrief()), "positive control: another candidate reads as it did")
    }
}
