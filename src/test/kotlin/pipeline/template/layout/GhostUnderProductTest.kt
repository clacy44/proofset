package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.product.breakoutReferences
import io.github.clacy44.creative.pipeline.template.product.breakoutRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** A ghost of a seam's rider that lies for more than half its area inside the product's box is not drawn at that size, and the origin says so in one sentence. */
@Tag("slow")
class GhostUnderProductTest {
    private val redRun by lazy { breakoutRun("ref-5-red", Style.GEOMETRIC) }

    private fun ghostsOf(layers: List<Layer>): List<Layer.Shape> = layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-\\d+-ghost(-\\d+)?").matches(it.slot.orEmpty()) }

    /** The sizes of the red reference that keep their ghost: it lies under the product for 0.29 (the story) and 0.48 (the billboard) of its area, measured before the rule. */
    private val kept = listOf("story", "billboard")

    /** The sizes that have no ghost at all: a band only, or no rider of the kind. */
    private val none = listOf("leaderboard", "large-leaderboard", "mobile-banner")

    @Test
    fun `a ghost mostly under the product is not drawn and the origin says so, and one that is mostly clear stays with no note`() {
        for (format in redRun.formats) {
            val document = redRun.build(format)
            val note = document.origin?.ghostNote
            val ghosts = ghostsOf(document.layers)

            when (format.id) {
                in kept -> {
                    assertTrue(ghosts.isNotEmpty(), "control, ${format.id}: the ghost stays where it is mostly clear")
                    assertNull(note, "control, ${format.id}: no note")

                    val product = layerBox(document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" })

                    for (ghost in ghosts) {
                        assertTrue(coveredArea(ghost, product) <= GHOST_COVERED_MAX, "control, ${format.id}: the ghost is covered by ${coveredArea(ghost, product)}")
                        assertTrue(coveredArea(ghost, Box(ghost.x, ghost.y, ghost.width, ghost.height)) > GHOST_COVERED_MAX, "positive control: a product over the whole ghost covers it")
                        assertEquals(0.0, coveredArea(ghost, Box(ghost.x + 10 * ghost.width, ghost.y, 10.0, 10.0)), 0.0, "control: a product moved away covers none of it")
                    }
                }
                in none -> assertNull(note, "${format.id}: no ghost, so no note")
                else -> {
                    assertEquals(emptyList(), ghosts.map { it.slot }, "${format.id}: no ghost is drawn under the product")
                    assertTrue(note != null && note.startsWith("The ") && note.endsWith("draws no ghost on the seam: the product stands over it."), "${format.id}: the note is '$note'")
                }
            }
        }
    }

    @Test
    fun `the bold reference has no ghost to lose and the lists of what was left out are untouched`() {
        for ((file, style) in breakoutReferences.filter { it.first == "ref-3-flash" }) {
            val run = breakoutRun(file, style)

            for (format in run.formats) {
                val origin = checkNotNull(run.build(format).origin)

                assertNull(origin.ghostNote, "$file ${format.id}: no ghost, so no note")
                assertTrue(origin.dropped.none { it.slot.contains("ghost") }, "$file ${format.id}: a ghost is never a left-out entry")
            }
        }
    }
}
