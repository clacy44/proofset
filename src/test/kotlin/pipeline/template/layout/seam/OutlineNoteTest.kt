package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** An outline the seam plans that is not drawn is recorded in the origin's list of what was left out, whatever took it out, so that a sheet and a review show it; one that is drawn leaves no note. */
class OutlineNoteTest {
    private val content = migasol.content(migasol.products.first(), "en")

    /** The same creative with its product located in the middle of the photograph: a stray outline is laid as a frame of the window only where the product is known. */
    private val located = content.copy(heroSubject = PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.42, 0.38, 0.16, 0.24), null).heroSubject())

    /** Drawn, left out and noted, and drawn as a frame of the window and told so, at every size of the two outlines, for [creative]. */
    private fun counts(creative: CreativeContent): Triple<Int, Int, Int> {
        var drawn = 0
        var noted = 0
        var laid = 0

        for (length in listOf(0.6, 0.05)) {
            val seam = seamOf(
                SeamKind.STRAIGHT,
                riders = listOf(riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = length).copy(color = "brand:surface"))
            )
            val template = tintedHero(seamTemplate(seam, circleButton = false), "brand:ink")

            for (format in builtInFormats()) {
                val document = assertIs<BuildResult.Built>(buildDocument(template, format, creative, migasol.tokens, exampleFonts), format.id).document
                val hasLayer = document.layers.any { it.slot == "rider-1-outline" }
                val note = document.origin?.dropped.orEmpty().filter { it.slot == "rider-1" }
                val planned = seamLines(seam, template.layouts.getValue(layoutClassOf(template, format)).hero, allFrames.first { it.first.id == format.id }.second).isNotEmpty()

                if (!planned)
                    continue

                val told = document.origin?.deviceNote.orEmpty().let { "the seam's outline" in it || "the frame inside the photograph" in it }

                // A line the build cannot show to read is taken out whole and told in the device note, not in the list the words' fit reads.
                assertEquals(if (hasLayer || told) 0 else 1, note.size, "${format.id} length $length")

                if (hasLayer)
                    drawn++
                else {
                    noted++

                    if (!told)
                        assertTrue("outline was left out" in note.single().reason, note.single().reason)
                }

                if (document.origin?.outlineNote?.startsWith("The outline is laid as a border inside the photograph's window") == true) {
                    laid++
                    assertTrue(hasLayer && note.isEmpty(), "${format.id} length $length: a frame that is told is drawn and is not listed as left out")
                }
            }
        }

        return Triple(drawn, noted, laid)
    }

    @Test
    fun `an outline that is drawn leaves no note in the list of what was left out, one that is not drawn leaves its note, and a frame laid for a stray outline is told, at every size`() {
        val (drawn, noted, laid) = counts(located)
        val (drawnUnknown, notedUnknown, laidUnknown) = counts(content)

        println("OUTLINE-NOTE located: drawn=$drawn noted=$noted laid=$laid; product not located: drawn=$drawnUnknown noted=$notedUnknown laid=$laidUnknown")
        // An outline that stands against the seam frames nothing: it is laid as a border inset in the window where the product is known and the border crosses nothing (OutlineFrameTest holds that frame), and is left out and noted where it does not.
        assertTrue(laid >= 1, "positive control: a frame was laid and told at $laid sizes")
        assertEquals(0, laidUnknown, "control: with no product located no frame is laid")
        assertTrue(noted < notedUnknown, "more outlines are left out where no product is located: $noted against $notedUnknown")
        assertEquals(drawn + noted, drawnUnknown + notedUnknown, "every planned outline is drawn or noted in both")
    }
}
