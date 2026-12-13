package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContext
import io.github.clacy44.creative.pipeline.template.layout.seam.keepClearLabeled
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.layout.seam.tintedHero
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.geom.Area
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An echo written on the photograph's side of a seam whose photograph has no tint is drawn on the ground's side instead, whole and in a color that reaches the line floor there,
 * clear of the words, the button, the logo and its plate and the badge; where the ground's side cannot hold it, it is left out whole and told.
 */
class GroundEchoTest {
    private val echo = Regex("rider-\\d+-echo-\\d+")

    /** The sizes the tests read: the billboard, the square, the story, and the skyscraper. */
    private val formats: List<Format> = listOf("billboard", "social-square", "story", "skyscraper").map { id -> builtInFormats().first { it.id == id } }

    private fun seam(kind: SeamKind) = seamOf(
        kind,
        lean = 24.0,
        depth = 0.12,
        bulge = SeamBulgeKind.OUT,
        riders = listOf(riderOf(1, RiderShape.ECHO, RiderPlace.PHOTO, thickness = "0.012u", length = 0.6).copy(color = "brand:surface", opacity = 1.0))
    )

    private fun built(kind: SeamKind, set: PictureSet, format: Format): CreativeDocument {
        val template = seamTemplate(seam(kind), circleButton = false).copy(directed = true)

        return (buildDocument(template, format, cellContent(set), migasol.tokens, exampleFonts) as BuildResult.Built).document
    }

    private fun linesOf(document: CreativeDocument): List<Pair<Int, Layer.Shape>> =
        document.layers.withIndex().filter { (_, layer) -> layer is Layer.Shape && echo.matches(layer.slot.orEmpty()) }.map { (i, layer) -> i to layer as Layer.Shape }

    private fun crosses(layer: Layer.Shape, box: Box): Boolean {
        val area = Area(shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points))

        return area.intersects(box.x, box.y, box.width, box.height)
    }

    /** The least contrast of the line against what can lie under it, or null where a photograph of unknown colors lies under it. */
    private fun contrastOf(document: CreativeDocument, index: Int, layer: Layer.Shape): Double? {
        val insets = Insets(top = 0.0, right = 0.0, bottom = 0.0, left = 0.0)
        val artboard = Artboard(width = document.artboard.width, height = document.artboard.height, background = null, safeArea = insets)
        val ground = GroundColors(CreativeDocument(artboard = artboard, layers = document.layers, origin = null), migasol.tokens)
        val under = ground.underPart(index, layer)

        if (under.photograph || under.colors.isEmpty())
            return null

        val paint = resolveColor((layer.fill as Fill.Solid).color, migasol.tokens)

        return under.colors.minOf { contrastRatio(mix(paint, layer.opacity, it.color), it.color) }
    }

    private fun groundSentence(format: Format) = "The ${aspectClassOf(format).subject} draws the seam's echo on the ground's side: on the photograph it cannot be shown to read."

    @Test
    fun `an echo on an untinted photograph lies on the ground, reaches the floor, meets no copy box, and is told, at every size where it is drawn`() {
        var drawn = 0

        for (kind in SeamKind.entries)
            for (set in PictureSet.entries)
                for (format in formats) {
                    val document = built(kind, set, format)
                    val lines = linesOf(document)
                    val note = document.origin?.deviceNote.orEmpty()
                    val where = "$kind $set ${format.id}"

                    if (lines.isEmpty()) {
                        assertFalse(groundSentence(format) in note, "$where: an echo that is told as drawn on the ground is drawn")
                        continue
                    }

                    assertEquals(3, lines.size, "$where: the echo is whole")
                    assertTrue(groundSentence(format) in note, "$where: the echo on the ground's side is told: $note")
                    val boxes = keepClearLabeled(document.layers, cellContext(set)).map { it.second } + document.layers.filter { it.slot == "logo-plate" }.map { Box(it.x, it.y, it.width, it.height) }

                    for ((index, line) in lines) {
                        val ratio = contrastOf(document, index, line)

                        assertTrue(ratio != null && ratio >= DEVICE_FLOOR, "$where: ${line.slot} reaches the floor on a ground the build knows: $ratio")
                        assertTrue(boxes.none { crosses(line, it) }, "$where: ${line.slot} meets a copy box")
                        assertTrue(line.width >= 3.0 || line.height >= 3.0, "$where: ${line.slot} is at the line's floor")
                    }

                    drawn++
                }

        assertTrue(drawn >= 4, "positive control: the echo is drawn on the ground at $drawn of the builds")
    }

    @Test
    fun `an echo whose ground side is full of words is left out whole and told as it was`() {
        var left = 0

        for (kind in SeamKind.entries)
            for (set in PictureSet.entries)
                for (format in formats) {
                    val document = built(kind, set, format)
                    val note = document.origin?.deviceNote.orEmpty()

                    if (linesOf(document).isNotEmpty())
                        continue

                    val word = aspectClassOf(format).subject

                    if ("The $word leaves out the seam's echo: it would lie on the photograph, whose colors the build does not know, and a line is drawn only where it can be shown to reach 3.00 to 1." in note) {
                        assertFalse(groundSentence(format) in note, "$kind $set ${format.id}: an echo that is left out is not told as drawn on the ground")
                        left++
                    }
                }

        assertTrue(left >= 1, "positive control: an echo whose ground side cannot hold it is left out and told at $left of the builds")
    }

    private val storyWords = "The story leaves out the lines of the seam's echo"

    private fun photographEchoSentence(format: Format) =
        "The ${aspectClassOf(format).subject} leaves out the seam's echo: it would lie on the photograph, whose colors the build does not know, and a line is drawn only where it can be shown to reach 3.00 to 1."

    private fun storyBuilt(kind: SeamKind, set: PictureSet, at: Double, length: Double, tint: Boolean): CreativeDocument {
        val rider = riderOf(1, RiderShape.ECHO, RiderPlace.PHOTO, thickness = "0.012u", length = length).copy(at = at, color = "brand:surface", opacity = 1.0)
        val base = seamTemplate(seamOf(kind, lean = 24.0, depth = 0.12, bulge = SeamBulgeKind.OUT, riders = listOf(rider)), circleButton = false).copy(directed = true)
        val template = if (tint) tintedHero(base, "brand:ink") else base
        val story = builtInFormats().first { it.id == "story" }

        return (buildDocument(template, story, cellContent(set), migasol.tokens, exampleFonts) as BuildResult.Built).document
    }

    @Test
    fun `a story tells its echo once whether it is drawn on the ground's side or left out for the photograph or yields to the words`() {
        val story = builtInFormats().first { it.id == "story" }
        var left = 0
        var yielded = 0

        for (kind in SeamKind.entries)
            for (set in listOf(PictureSet.PHOTO, PictureSet.SMALL))
                for (at in listOf(0.2, 0.5, 0.8))
                    for (length in listOf(0.4, 0.7, 1.0)) {
                        val where = "$kind $set at $at length $length"
                        val plain = storyBuilt(kind, set, at, length, tint = false)
                        val note = plain.origin?.deviceNote.orEmpty()
                        val ring = plain.origin?.ringNote.orEmpty()
                        val toldMoved = groundSentence(story) in note
                        val toldPhotograph = photographEchoSentence(story) in note
                        val toldYield = storyWords in ring

                        assertTrue(listOf(toldMoved, toldPhotograph, toldYield).count { it } <= 1, "$where: the echo is told once, and is told moved=$toldMoved, photograph=$toldPhotograph, yielding=$toldYield")

                        if (toldPhotograph)
                            left++

                        if (storyWords in storyBuilt(kind, set, at, length, tint = true).origin?.ringNote.orEmpty())
                            yielded++
                    }

        assertTrue(left >= 1, "positive control: a story leaves the echo out for the photograph at $left of the builds")
        assertTrue(yielded >= 1, "positive control: on a tinted photograph the story's lines yield to the words at $yielded of the builds")
    }

    private fun overlap(a: Layer.Shape, b: Layer.Shape): Boolean {
        val shared = Area(shapePath(a.shape, Box(a.x, a.y, a.width, a.height), a.cornerRadius, a.points))
        shared.intersect(Area(shapePath(b.shape, Box(b.x, b.y, b.width, b.height), b.cornerRadius, b.points)))

        return !shared.isEmpty
    }

    private fun twoEchoes(kind: SeamKind, first: Pair<Double, Double>?, second: Pair<Double, Double>, format: Format, set: PictureSet): CreativeDocument {
        val one = first?.let { riderOf(1, RiderShape.ECHO, RiderPlace.PHOTO, thickness = "0.012u", length = it.second).copy(at = it.first, color = "brand:surface", opacity = 1.0) }
        val two = riderOf(2, RiderShape.ECHO, RiderPlace.GROUND, thickness = "0.012u", length = second.second).copy(at = second.first, color = "brand:accent", opacity = 1.0)
        val seam = seamOf(kind, lean = 24.0, depth = 0.12, bulge = SeamBulgeKind.OUT, riders = listOfNotNull(one, two))
        val template = seamTemplate(seam, circleButton = false).copy(directed = true)

        return (buildDocument(template, format, cellContent(set), migasol.tokens, exampleFonts) as BuildResult.Built).document
    }

    private fun linesOf(document: CreativeDocument, rider: Int): List<Layer.Shape> =
        document.layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-$rider-echo-\\d+").matches(it.slot.orEmpty()) }

    @Test
    fun `an echo moved to the ground's side keeps clear of the seam's other riders there, and is left out and told where it cannot`() {
        var apart = 0
        var left = 0

        for (kind in SeamKind.entries)
            for (set in PictureSet.entries)
                for (format in formats) {
                    val where = "$kind $set ${format.id}"
                    val over = twoEchoes(kind, 0.3 to 0.4, 0.35 to 0.4, format, set)
                    val alone = twoEchoes(kind, null, 0.35 to 0.4, format, set)
                    val moved = linesOf(over, 1)
                    val others = linesOf(over, 2)

                    assertTrue(moved.none { line -> others.any { overlap(line, it) } }, "$where: the echo moved to the ground's side lies over the other rider's echo")
                    assertEquals(linesOf(alone, 2).size, others.size, "$where: the other rider's echo is drawn as it is without the moved one")

                    if (moved.isEmpty() && photographEchoSentence(format) in over.origin?.deviceNote.orEmpty())
                        left++

                    val clear = twoEchoes(kind, 0.3 to 0.4, 0.9 to 0.2, format, set)

                    if (groundSentence(format) in clear.origin?.deviceNote.orEmpty()) {
                        assertEquals(3, linesOf(clear, 1).size, "$where: the echo moved clear of the other rider is whole")
                        apart++
                    }
                }

        assertTrue(left >= 1, "positive control: an echo that cannot keep clear of the other rider is left out and told at $left of the builds")
        assertTrue(apart >= 1, "positive control: an echo whose ground's side is clear of the other rider is drawn there at $apart of the builds")
    }
}
