package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import kotlin.test.Test
import kotlin.test.assertEquals

class SeveralThingsTest {
    private fun image(id: String, slot: String, asset: String, visible: Boolean = true) = Layer.Image(
        id = id,
        name = id,
        slot = slot,
        x = 0.0,
        y = 0.0,
        width = 100.0,
        height = 100.0,
        visible = visible,
        asset = asset
    )

    private fun documentOf(vararg layers: Layer) = CreativeDocument(
        artboard = Artboard(width = 1080, height = 1080, safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
        layers = layers.toList()
    )

    private val pieces = mapOf("many" to 3, "two" to 2, "one" to 1)

    private fun outcomes(document: CreativeDocument) = severalThingsOutcomes(document) { pieces[it] ?: 1 }

    @Test
    fun `a product picture that holds three things is a note to look at, in the words of the review`() {
        val found = outcomes(documentOf(image("product", "product", "many")))

        val note = found.single()
        assertEquals(Status.NOT_CHECKED, note.status)
        assertEquals("product", note.layerId)
        assertEquals("The product picture holds 3 separate things: check that every one of them is the product.", note.message)
    }

    @Test
    fun `a product picture that holds one thing, or one not known to hold more, has no note`() {
        assertEquals(emptyList(), outcomes(documentOf(image("product", "product", "one"))))
        assertEquals(emptyList(), outcomes(documentOf(image("product", "product", "unknown"))))
    }

    @Test
    fun `only the product picture is looked at, so a backdrop or a photograph that holds several things has no note`() {
        val document = documentOf(image("backdrop", "backdrop", "many"), image("hero", "hero", "two"))

        assertEquals(emptyList(), outcomes(document))
    }

    @Test
    fun `a product picture that is hidden has no note`() {
        assertEquals(emptyList(), outcomes(documentOf(image("product", "product", "two", visible = false))))
    }
}
