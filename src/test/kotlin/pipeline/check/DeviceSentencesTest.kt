package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What a person is told in the review of the devices the layout moved or left out: no id of a slot, no word of the engine, and one sentence for one fact. */
class DeviceSentencesTest {
    private fun reviewed(vararg dropped: DroppedSlot): List<CheckOutcome> {
        val built = builtCreative(larkwell, "social-square", "en", withBadge = false)
        val origin = assertNotNull(built.document.origin)
        val document: CreativeDocument = built.document.copy(origin = origin.copy(dropped = dropped.toList(), plateNote = null, polishNote = null))

        return review(document, built.renderContext, larkwell.kit)
    }

    private val moved = DroppedSlot("rider-2", STROKE_MOVED + "top left corner to the top right corner: the words, the logo, the badge or the product stand there; it is not left out", DropKind.NO_ROOM)
    private val band = DroppedSlot("rider-1", "the seam's band was left out: it would lie over the badge or the logo", DropKind.NO_ROOM)

    @Test
    fun `a stroke that was moved is told once as a move and is not listed as left out`() {
        val outcomes = reviewed(moved)

        assertEquals(listOf("Nothing was left out of the layout."), outcomes.filter { it.check == "layout_dropped" }.map { it.message })
        assertEquals(
            listOf("A corner stroke was moved from the top left corner to the top right corner, where the words, the logo, the badge and the product do not stand."),
            outcomes.filter { it.check == "layout_finished" }.map { it.message }
        )
        assertTrue(outcomes.none { "rider" in it.message || "left out: its stroke" in it.message }, outcomes.map { it.message }.toString())
    }

    @Test
    fun `a device that was left out is told in one sentence with no slot id and no word layer`() {
        val told = reviewed(band).filter { it.check == "layout_dropped" }.map { it.message }

        assertEquals(listOf("The seam's band was left out: it would lie over the badge or the logo."), told)
        assertFalse(told.any { "rider" in it || "layer" in it })
    }

    @Test
    fun `control, a slot that is not a device keeps its sentence and a moved stroke beside a left out band is told apart from it`() {
        val eyebrow = DroppedSlot("eyebrow", "not enough room", DropKind.NO_ROOM)
        val sunHalo = DroppedSlot("sun-halo", "the reason", DropKind.NO_ROOM)
        val outcomes = reviewed(eyebrow, sunHalo, band, moved)

        assertEquals(
            listOf(
                "The eyebrow was left out: not enough room.",
                "The sun-halo layer was left out: the reason.",
                "The seam's band was left out: it would lie over the badge or the logo."
            ),
            outcomes.filter { it.check == "layout_dropped" }.map { it.message }
        )
        assertEquals(1, outcomes.count { it.check == "layout_finished" && "was moved" in it.message })
    }
}
