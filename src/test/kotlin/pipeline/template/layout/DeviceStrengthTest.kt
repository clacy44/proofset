package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.layout.seam.tintedHero
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A line or a dot of a seam's rider is drawn at full strength or left out whole, with a sentence: where a photograph whose colors the build does not know lies under it, where
 * it reaches under 3 to 1 against what it lies on, and (a line) where the product would cut it. The same fixtures with the photograph tinted, and the rider on the flat ground, keep it.
 */
class DeviceStrengthTest {
    /** The riders are drawn in the surface color, which reads on a tint of the ink and of the primary. */
    private val color = "brand:surface"

    private fun templateOf(seam: SeamSpec, tint: Boolean): Template {
        val base = seamTemplate(seam.copy(riders = seam.riders.map { it.copy(color = color) }), circleButton = false)

        return if (tint) tintedHero(base, "brand:ink") else base
    }

    /** The document at every built-in size where [seam] builds, with its format, on [set]. */
    private fun builds(seam: SeamSpec, tint: Boolean, set: PictureSet = PictureSet.PHOTO): List<Pair<Format, CreativeDocument>> {
        val template = templateOf(seam, tint)

        return builtInFormats().mapNotNull { format ->
            (buildDocument(template, format, cellContent(set), migasol.tokens, exampleFonts) as? BuildResult.Built)?.let { format to it.document }
        }
    }

    private fun parts(document: CreativeDocument, kind: DeviceKind, rider: Int): Int =
        document.layers.count { layer -> layer.slot?.let { kind.keyOf(it) } == "rider-$rider-${kind.name.lowercase()}" }

    private fun photographLine(format: Format, device: String): String {
        val word = aspectClassOf(format).subject

        return "The $word leaves out the $device: it would lie on the photograph, whose colors the build does not know, and a line is drawn only where it can be shown to reach 3.00 to 1."
    }

    private fun arcWith(vararg riders: Pair<RiderShape, RiderPlace>) = seamOf(
        SeamKind.ARC,
        lean = 24.0,
        depth = 0.12,
        bulge = SeamBulgeKind.IN,
        riders = riders.mapIndexed { i, (kind, side) -> riderOf(i + 1, kind, side, thickness = "0.035u", length = 0.5) }
    )

    @Test
    fun `an outline on a photograph of unknown colors is left out whole and told, and on a tinted photograph it stays`() {
        val seam = seamOf(SeamKind.STRAIGHT, riders = listOf(riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = 0.5)))
        val plain = builds(seam, tint = false).toMap()
        val tinted = builds(seam, tint = true)
        val kept = tinted.filter { (_, document) -> parts(document, DeviceKind.OUTLINE, 1) > 0 }

        assertTrue(kept.isNotEmpty(), "positive control: on the tinted photograph an outline is drawn at ${kept.size} sizes")

        for ((format, document) in plain)
            assertEquals(0, parts(document, DeviceKind.OUTLINE, 1), "${format.id}: no outline lies on the photograph of unknown colors")

        for ((format, _) in kept) {
            val note = plain.getValue(format).origin?.deviceNote.orEmpty()

            assertTrue(photographLine(format, "seam's outline") in note || photographLine(format, "frame inside the photograph") in note, "${format.id}: the outline left out is told: $note")
        }
    }

    @Test
    fun `a frame refused because it would lie on the photograph is not listed among what the layout left out`() {
        val seam = seamOf(SeamKind.STRAIGHT, riders = listOf(riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = 0.5)))
        var refused = 0

        for ((format, document) in builds(seam, tint = false)) {
            if (photographLine(format, "frame inside the photograph") !in document.origin?.deviceNote.orEmpty())
                continue

            assertEquals(emptyList(), document.origin?.dropped.orEmpty().filter { it.slot == "rider-1" }, "${format.id}: the frame left out is told in the device note only")
            assertNull(document.origin?.outlineNote?.takeIf { "frame neither" in it }, "${format.id}: no second sentence for the same frame")
            refused++
        }

        assertTrue(refused > 0, "positive control: a frame is refused at $refused sizes")
    }

    @Test
    fun `an echo on the photograph's side is left out whole and told, one on the flat ground stays, and on a tinted photograph the echo stays`() {
        val seam = arcWith(RiderShape.ECHO to RiderPlace.PHOTO, RiderShape.ECHO to RiderPlace.GROUND)
        val plain = builds(seam, tint = false)
        val tintedKept = builds(seam, tint = true).filter { (_, document) -> parts(document, DeviceKind.ECHO, 1) > 0 }

        assertTrue(tintedKept.isNotEmpty(), "positive control: on the tinted photograph the echo is drawn at ${tintedKept.size} sizes")
        assertTrue(plain.any { (_, document) -> parts(document, DeviceKind.ECHO, 2) > 0 }, "control: an echo on the flat ground is drawn")
        val plainByFormat = plain.toMap()
        var left = 0

        for ((format, _) in tintedKept) {
            val document = plainByFormat.getValue(format)
            val note = document.origin?.deviceNote.orEmpty()
            val drawnOnGround = "The ${aspectClassOf(format).subject} draws the seam's echo on the ground's side: on the photograph it cannot be shown to read."

            if (parts(document, DeviceKind.ECHO, 1) > 0)
                assertTrue(drawnOnGround in note, "${format.id}: an echo that is drawn on a photograph of unknown colors is drawn on the ground's side and told")
            else {
                assertTrue(photographLine(format, "seam's echo") in note, "${format.id}: the echo left out is told")
                left++
            }
        }

        assertTrue(left >= 1, "positive control: an echo that the ground's side cannot hold is left out and told at $left sizes")
    }

    @Test
    fun `a line the product would cut in pieces is left out whole and told`() {
        val seam = arcWith(RiderShape.ECHO to RiderPlace.PHOTO, RiderShape.ECHO to RiderPlace.GROUND)
        val cut = builds(seam, tint = true, set = PictureSet.CUTOUT)
        val word = { format: Format -> aspectClassOf(format).subject }
        val told = cut.filter { (format, document) ->
            "The ${word(format)} leaves out the seam's echo: the product would stand over it and cut it in pieces." in document.origin?.deviceNote.orEmpty()
        }

        assertTrue(told.isNotEmpty(), "the product cuts an echo at ${told.size} sizes of the cut-out")

        for ((format, document) in told)
            assertTrue(parts(document, DeviceKind.ECHO, 1) == 0 || parts(document, DeviceKind.ECHO, 2) == 0, "${format.id}: the echo that the product cuts is left out whole")

        assertTrue(cut.any { (_, document) -> parts(document, DeviceKind.ECHO, 2) > 0 || parts(document, DeviceKind.ECHO, 1) > 0 }, "positive control: an echo stays at some size of the cut-out")
    }

    @Test
    fun `dots of the seam on a photograph of unknown colors are left out whole and told, and on the flat ground and on a tinted photograph they stay`() {
        val seam = arcWith(RiderShape.DOTS to RiderPlace.GROUND, RiderShape.DOTS to RiderPlace.PHOTO)
        val plain = builds(seam, tint = false, set = PictureSet.CUTOUT)
        val tinted = builds(seam, tint = true, set = PictureSet.CUTOUT)

        assertTrue(plain.any { (_, document) -> parts(document, DeviceKind.DOTS, 1) > 0 }, "control: dots on the flat ground are drawn")
        assertTrue(tinted.any { (_, document) -> parts(document, DeviceKind.DOTS, 2) > 0 }, "positive control: dots on the tinted photograph are drawn")

        var told = 0

        for ((format, document) in plain) {
            assertEquals(0, parts(document, DeviceKind.DOTS, 2), "${format.id}: no dots lie on the photograph of unknown colors")

            if ("The ${aspectClassOf(format).subject} leaves out the dots: they would lie on the photograph, whose colors the build does not know, and dots are drawn only where they can be shown to reach 3.00 to 1." in document.origin?.deviceNote.orEmpty())
                told++
        }

        assertTrue(told > 0, "the dots left out are told at $told sizes")
    }

    @Test
    fun `dots asked at a corner on a bare photograph are drawn at the corner that holds them and told as moved, and left out whole and told where none does`() {
        val seam = arcWith(RiderShape.DOTS to RiderPlace.CORNER)
        val moved = Regex("draws the dots at the .+ corner: at the .+ corner they would lie on the photograph or meet something\\.")
        val none = "leaves out the dots: no corner holds them whole"
        val plain = builds(seam, tint = false)
        val note = { document: CreativeDocument -> document.origin?.deviceNote.orEmpty() }
        val drawnAt = plain.filter { (_, document) -> moved.containsMatchIn(note(document)) }
        val leftOut = plain.filter { (_, document) -> none in note(document) }

        assertTrue(drawnAt.isNotEmpty(), "positive control: dots are moved at ${drawnAt.size} sizes")
        assertTrue(leftOut.isNotEmpty(), "positive control: no corner holds the dots at ${leftOut.size} sizes")

        for ((format, document) in drawnAt)
            assertTrue(parts(document, DeviceKind.DOTS, 1) > 0, "${format.id}: the dots moved are drawn")

        for ((format, document) in leftOut)
            assertEquals(0, parts(document, DeviceKind.DOTS, 1), "${format.id}: the dots no corner holds are left out whole")

        assertTrue(builds(seam, tint = true).any { (_, document) -> parts(document, DeviceKind.DOTS, 1) > 0 && "the dots" !in note(document) }, "control: on the tinted photograph the dots stay where they were asked")
    }

    @Test
    fun `a device of dots is told once, moved or left out, at every size and on every picture`() {
        val cases = listOf(RiderPlace.CORNER, RiderPlace.GROUND, RiderPlace.PHOTO).flatMap { place ->
            listOf(true, false).flatMap { tint -> PictureSet.entries.map { Triple(place, tint, it) } }
        }
        var told = 0

        for ((place, tint, set) in cases) {
            for ((format, document) in builds(arcWith(RiderShape.DOTS to place), tint, set)) {
                val sentences = Regex("The \\w+ (?:leaves out|draws) the dots").findAll(document.origin?.deviceNote.orEmpty()).count()

                assertTrue(sentences <= 1, "${format.id}: the dots on ${place.name.lowercase()} (tinted: $tint, $set) are told $sentences times")
                told += sentences
            }
        }

        assertTrue(told > 0, "positive control: dots are told at $told of the sizes")
    }

    @Test
    fun `dots that reach under 3 to 1 against what they lie on are left out whole and told with their ratio`() {
        val low = Regex("leaves out the dots: they are \\d\\.\\d\\d to 1 against what they lie on, under the 3\\.00 to 1 dots need\\.")
        val seam = arcWith(RiderShape.DOTS to RiderPlace.GROUND)
        val faint = tintedHero(templateOf(seam, tint = false), "brand:surface")
        val told = builtInFormats().count { format ->
            val document = assertIs<BuildResult.Built>(buildDocument(faint, format, cellContent(PictureSet.PHOTO), migasol.tokens, exampleFonts)).document

            parts(document, DeviceKind.DOTS, 1) == 0 && low.containsMatchIn(document.origin?.deviceNote.orEmpty())
        }

        assertTrue(told > 0, "dots that read 1 to 1 against a tint of their own color are left out and told at $told sizes")
    }
}
