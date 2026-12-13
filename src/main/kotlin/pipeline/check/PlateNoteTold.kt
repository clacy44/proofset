package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.template.layout.PLATE_GAP_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_PRODUCT_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_WORDS_NOTE
import io.github.clacy44.creative.pipeline.template.layout.wordSlots

/** The slots of the pictures, which the sentence about the product speaks of. */
private val pictureSlots = PICTURE_WINDOW_SLOTS + "product"

/** The sentences that speak of the words. */
private val wordsSentences = setOf(PLATE_GAP_NOTE, PLATE_WORDS_NOTE)

/** Whether a person changed the property [name] of a layer of [slots] by hand. */
private fun CreativeDocument.changed(slots: Set<String>, name: String): Boolean = layers.any { it.slot in slots && name in it.overrides }

/**
 * The plate's note of [document] as far as it is still true of it: each sentence is kept only while what it speaks of stands as the
 * finishing build left it. The sentences about the logo and its plate are dropped once a person moved, resized, hid or deleted either;
 * the sentences about the words once any line of words or the button was moved, resized or deleted; the sentence about the product once a
 * picture was moved, resized, cropped or deleted. Null where no sentence is left.
 */
internal fun toldPlateNote(document: CreativeDocument): String? {
    val note = document.origin?.plateNote ?: return null
    val logoMoved = document.placedByHand(plateSlots) || document.changed(plateSlots, "visible")
    val wordsMoved = document.placedByHand(wordSlots)
    val pictureMoved = document.placedByHand(pictureSlots) || document.changed(pictureSlots, "crop")

    return note.split(Regex("(?<=[.!?])\\s+"))
        .filter { it.isNotBlank() }
        .filterNot { sentence ->
            when (sentence) {
                in wordsSentences -> wordsMoved || logoMoved
                PLATE_PRODUCT_NOTE -> pictureMoved || logoMoved
                else -> logoMoved
            }
        }
        .joinToString(" ")
        .takeIf { it.isNotEmpty() }
}
