package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.trackOverrides
import io.github.clacy44.creative.pipeline.template.layout.PLATE_GAP_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_PRODUCT_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_ROOM_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_WORDS_NOTE
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val ALL_SENTENCES = "$PLATE_ROOM_NOTE $PLATE_GAP_NOTE $PLATE_WORDS_NOTE $PLATE_PRODUCT_NOTE"

/**
 * The review tells each sentence of the plate's note only while what the sentence speaks of stands as the finishing build left it: the logo and the plate for the room, the
 * edge and the width, the words for the gap and the cut back from the words, the picture for the plate kept off the product.
 */
class PlateNoteToldTest {
    private val built = builtCreative()
    private val noted: CreativeDocument = built.document.let { document ->
        val plate = document.layers.filterIsInstance<Layer.Shape>().first().copy(id = "logo-plate", slot = "logo-plate")

        document.copy(layers = document.layers + plate, origin = assertNotNull(document.origin).copy(plateNote = ALL_SENTENCES))
    }

    private fun told(document: CreativeDocument): String? =
        review(document, built.renderContext, migasol.kit).of("layout_finished").singleOrNull()?.message

    private fun edited(slot: String, change: (Layer) -> Layer): CreativeDocument {
        val layer = noted.layers.first { it.slot == slot }

        return trackOverrides(noted, noted.copy(layers = noted.layers.map { if (it === layer) change(it) else it }))
    }

    private fun Layer.movedRight(): Layer = when (this) {
        is Layer.Text -> copy(x = x + 5.0)
        is Layer.Image -> copy(x = x + 5.0)
        else -> this
    }

    @Test
    fun `a line of words that a person moved takes away the sentences about the words and leaves the others`() {
        assertEquals(ALL_SENTENCES, told(noted), "positive control: the document as built tells every sentence")

        val headlineMoved = told(edited("headline") { it.movedRight() })

        assertEquals("$PLATE_ROOM_NOTE $PLATE_PRODUCT_NOTE", headlineMoved)
    }

    @Test
    fun `a picture that a person moved takes away the sentence about the product and leaves the others`() {
        val slot = noted.layers.filterIsInstance<Layer.Image>().first { it.slot != null }.slot!!
        val moved = edited(slot) { it.movedRight() }

        assertTrue("x" in moved.layers.first { it.slot == slot }.overrides, "precondition: the save recorded the move")
        assertEquals("$PLATE_ROOM_NOTE $PLATE_GAP_NOTE $PLATE_WORDS_NOTE", told(moved))
    }
}
