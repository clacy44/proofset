package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The comparison that chooses between builds counts the slots a build leaves out, never a seam's rider that was left out as a decoration. */
class LeavesNoMoreThanTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    private val plain: CreativeDocument = assertIs<BuildResult.Built>(
        buildDocument(checkNotNull(builtInTemplate("diagonal")), format, migasol.content(migasol.products.first(), "en"), migasol.tokens, exampleFonts)
    ).document

    private fun with(slot: String, reason: String): CreativeDocument {
        val origin = checkNotNull(plain.origin)

        return plain.copy(origin = origin.copy(dropped = origin.dropped + DroppedSlot(slot, reason, DropKind.NO_ROOM)))
    }

    @Test
    fun `two builds that differ only by a rider left out compare as equal, both ways`() {
        val left = with("rider-1", "the seam's band was left out: it would lie over the badge or the logo")

        assertTrue(left.leavesNoMoreThan(plain))
        assertTrue(plain.leavesNoMoreThan(left))
    }

    @Test
    fun `a slot of the words that is left out still counts, which is the control`() {
        assertFalse(with("legal", "no room").leavesNoMoreThan(plain))
    }
}
