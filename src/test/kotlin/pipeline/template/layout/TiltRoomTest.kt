package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.compiler.withHeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.product.BreakoutRun
import io.github.clacy44.creative.pipeline.template.product.breakoutRun
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The room for the product and the angle of the headline are two second builds: the room is decided first, level, and the angle is tried on the build it kept. */
@Tag("slow")
class TiltRoomTest {
    private fun tilted(template: Template): Template = template.copy(
        layouts = template.layouts.mapValues { (shape, layout) -> withHeadlineTilt(layout, shape != AspectClass.STRIP) },
        story = template.story?.let { withHeadlineTilt(it, true) }
    )

    private fun productOf(document: CreativeDocument) = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }

    private fun headline(document: CreativeDocument) = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

    private fun BreakoutRun.pair(id: String): Pair<CreativeDocument, CreativeDocument> {
        val format = formats.first { it.id == id }

        return build(format, accepted.template) to build(format, tilted(accepted.template))
    }

    @Test
    fun `at a size where the room is taken, the tilted build has the same room and the same product box as its level twin`() {
        val run = breakoutRun("ref-3-flash", Style.BOLD)
        var turned = 0

        // The sizes where the room is taken for the flash (SeamRoomBuildTest): the medium rectangle is not among them, since its legal line keeps its room and the product stands inside the window.
        for (id in listOf("half-page", "social-landscape", "email-banner")) {
            val (level, tiltedDocument) = run.pair(id)
            val where = "ref-3-flash $id"

            assertNotNull(level.origin?.roomNote, "$where: the room is taken in the level build")
            assertEquals(level.origin.roomNote, tiltedDocument.origin?.roomNote, "$where: a tilt never changes whether the room is taken")

            val before = assertNotNull(productOf(level))
            val after = assertNotNull(productOf(tiltedDocument))
            assertTrue(abs(before.x - after.x) <= 0.5 && abs(before.y - after.y) <= 0.5 && abs(before.width - after.width) <= 0.5 && abs(before.height - after.height) <= 0.5, "$where: the product box is the level twin's")

            if (headline(tiltedDocument).rotation != 0.0)
                turned++
        }

        assertTrue(turned >= 1, "the headline is turned at one of the sizes where the room is taken")
    }

    @Test
    fun `where the room is not taken the tilt does not take it, and where it is taken at every size the angle is tried on that build`() {
        val run = breakoutRun("ref-5-red", Style.GEOMETRIC)
        var checked = 0

        for (format in run.formats) {
            val (level, tiltedDocument) = run.pair(format.id)
            val taken = level.origin?.roomNote != null

            assertEquals(taken, tiltedDocument.origin?.roomNote != null, "${format.id}: the room is taken in both or in neither")

            if (headline(tiltedDocument).rotation != 0.0 && !taken)
                checked++

            if (headline(tiltedDocument).rotation == 0.0)
                assertEquals(level.copy(origin = level.origin?.copy(tiltNote = tiltedDocument.origin?.tiltNote)), tiltedDocument, "${format.id}: a build that stays level is the level twin")
        }

        assertTrue(checked >= 1, "control: at least one size is turned where the room is not taken")
        assertNull(run.pair("leaderboard").second.origin?.tiltNote)
    }
}
