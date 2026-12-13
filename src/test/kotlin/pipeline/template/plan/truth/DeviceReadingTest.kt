package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private fun part(slot: String, x: Double, y: Double, visible: Boolean = true) =
    Layer.Shape(id = slot, name = slot, slot = slot, x = x, y = y, width = 100.0, height = 100.0, visible = visible, shape = ShapeKind.RECT)

private fun documentOf(layers: List<Layer>, origin: Origin? = null) = CreativeDocument(
    artboard = Artboard(width = 1000, height = 1000, safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
    layers = layers,
    origin = origin
)

class DeviceReadingTest {
    @Test
    fun `each visible layer of a rider is read at the corner its box center lies in`() {
        val document = documentOf(
            listOf(
                part("rider-1-swath-1", 0.0, 0.0),
                part("rider-1-swath-2", 900.0, 900.0),
                part("rider-2-dots-1", 900.0, 0.0),
                part("rider-2-dots-2", 0.0, 0.0, visible = false),
                part("hero", 0.0, 900.0)
            )
        )

        val read = readDevices(document, "1000x1000")

        assertEquals(mapOf(RiderKind.SWATH to setOf(FrameCorner.TOP_LEFT, FrameCorner.BOTTOM_RIGHT), RiderKind.DOTS to setOf(FrameCorner.TOP_RIGHT)), read.corners)
        assertFalse(RiderKind.BAND in read.corners)
    }

    @Test
    fun `the builders sentences are read from the origin, the device note and the slide note and the reason of each moved stroke`() {
        val moved = "${STROKE_MOVED}bottom left corner to the bottom right corner: the words stand there; it is not left out"
        val origin = Origin(
            templateId = "t",
            formatId = "f",
            productId = "p",
            locale = "en",
            dropped = listOf(DroppedSlot("rider-1", moved, DropKind.NO_ROOM), DroppedSlot("badge", "no room", DropKind.NO_ROOM)),
            slideNote = "The wide draws the swath along the top edge: a reason.",
            deviceNote = "The square leaves out the dots: a reason. The square draws the dots at the bottom right corner: another."
        )

        val read = readDevices(documentOf(emptyList(), origin), "1000x1000")

        assertEquals(
            listOf("The square leaves out the dots: a reason.", "The square draws the dots at the bottom right corner: another.", "The wide draws the swath along the top edge: a reason."),
            read.notes
        )
        assertEquals(listOf(moved), read.moves)
    }

    @Test
    fun `a stroke that runs out of the frame is read where it shows, the dots of a fan together, and a mark outside the frame not at all`() {
        val document = documentOf(
            listOf(
                part("rider-1-swath-1", 450.0, -50.0),
                part("rider-1-swath-2", 2000.0, 2000.0),
                part("rider-2-dots-1", 0.0, 0.0),
                part("rider-2-dots-2", 900.0, 0.0)
            )
        )

        val read = readDevices(document, "1000x1000", Box(0.0, 0.0, 1000.0, 1000.0))

        assertEquals(mapOf(RiderKind.SWATH to setOf(FrameCorner.TOP_RIGHT), RiderKind.DOTS to setOf(FrameCorner.TOP_RIGHT)), read.corners)
    }
}
