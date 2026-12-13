package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The polish's sentences tell what the polish did: a legal line that stands further under the button, a button that stands higher over the legal line, a subheadline
 * that no longer ends on one word. A room or a gap trial that moves the whole column of words down or up leaves the gap between the legal line and the button as it was,
 * and no polish was kept, so no polish sentence is told.
 */
class PolishToldTest {
    private val live = finishCases(finishTemplates().take(3))

    private fun columnShifted(document: CreativeDocument, by: Double): CreativeDocument = document.copy(
        layers = document.layers.map {
            when {
                it is Layer.Logo -> it.copy(x = it.x + 3.0)
                it.slot == "logo-plate" -> (it as Layer.Shape).copy(x = it.x + 3.0)
                it.slot == "legal" || it is Layer.Cta -> it.shifted(by)
                else -> it
            }
        }
    )

    private fun Layer.shifted(by: Double): Layer = when (this) {
        is Layer.Text -> copy(y = y + by)
        is Layer.Cta -> copy(y = y + by)
        else -> this
    }

    @Test
    fun `a room trial that moves the legal line and the button together tells no polish sentence, because the gap under the button did not change`() {
        var told = 0
        var admitted = 0

        for (case in live.filter { it.template.directed && isLopsided(it.judged) && !needsPolish(it.judged, it.context) }) {
            val shifted = BuildResult.Built(columnShifted(case.first.document, 6.0))
            val result = finishDecided(case.template, case.first, BuildOptions(), case.content, case.format, case.context, build = { asked ->
                if (asked.plateRoom) shifted else case.first
            })
            val origin = (result as BuildResult.Built).document.origin

            if (PLATE_ROOM_NOTE in origin?.plateNote.orEmpty()) {
                admitted++

                if (origin?.polishNote != null)
                    told++
            }
        }

        assertTrue(admitted > 0, "positive control: the room trial that moved the column was kept at $admitted sizes")
        assertEquals(0, told, "polish sentences told for a room trial that only moved the column")
        assertNull(null)
    }
}
