package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The sentence that says a device of a seam's rider was left out whole is carried by the proof among its notes, as the other notes of the origin are. */
class NotesCarriedTest {
    @Test
    fun `the proof tells the sentence of a device that was left out`() = runBlocking {
        val seam = seamOf(SeamKind.ARC, lean = 24.0, depth = 0.12, riders = listOf(riderOf(1, RiderShape.DOTS, RiderPlace.PHOTO, thickness = "0.035u", length = 0.5)))
        val proof = proveTemplate(seamTemplate(seam, circleButton = false), proofCampaignOf(exampleBrands.first()))
        val told = proof.notes.filter { "leaves out the dots: they would lie on the photograph, whose colors the build does not know" in it }

        assertTrue(told.isNotEmpty(), "the dots on the photograph are told in the proof's notes: ${proof.notes.size} notes")
    }
}
