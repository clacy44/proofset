package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.seamProblems
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The layers of a seam, where they sit in a built document, and when there are none. */
class SeamLayersTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second

    @Test
    fun `no seam, a masked picture, no picture and a window with no inner edge or no facing pair give no layers`() {
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(riderOf(1, RiderShape.BAND, RiderPlace.PHOTO)))
        val right = windowOf("0.45w", "0h", "0.55w", "1h")
        assertEquals(emptyList(), seamLayers(null, right, square))
        assertEquals(emptyList(), seamLayers(seam, null, square))
        assertEquals(emptyList(), seamLayers(seam, right.copy(mask = Mask(ShapeKind.ELLIPSE)), square), "a masked picture")
        assertEquals(emptyList(), seamLayers(seam, windowOf("0w", "0h", "1w", "1h"), square), "all four sides on the border")
        assertEquals(emptyList(), seamLayers(seam, windowOf("0.1w", "0.1h", "0.8w", "0.8h"), square), "four inner edges")
        assertEquals(emptyList(), seamLayers(seam, windowOf("0.3w", "0.3h", "0.7w", "0.7h"), square), "two edges that do not face")
        assertEquals(emptyList(), seamLayers(seam, windowOf("2w", "0h", "1w", "1h"), square), "a window off the artboard")
    }

    @Test
    fun `a straight seam has no wedge, a diagonal and an arc each have one named for the edge, and two facing edges have two`() {
        val band = listOf(riderOf(1, RiderShape.BAND, RiderPlace.PHOTO))
        assertEquals(listOf("rider-1-band"), seamLayers(seamOf(SeamKind.STRAIGHT, riders = band), windows[0].second, square).map { it.id })

        for (shape in listOf(SeamKind.DIAGONAL, SeamKind.ARC)) {
            val seam = seamOf(shape, lean = 24.0, depth = 0.12, riders = band)
            assertEquals(listOf("seam-wedge-left", "rider-1-band"), seamLayers(seam, windows[0].second, square).map { it.id })
            assertEquals(listOf("seam-wedge-right", "rider-1-band"), seamLayers(seam, windows[1].second, square).map { it.id })
            assertEquals(listOf("seam-wedge-bottom", "rider-1-band"), seamLayers(seam, windows[2].second, square).map { it.id })
            assertEquals(listOf("seam-wedge-top", "rider-1-band"), seamLayers(seam, windows[3].second, square).map { it.id })
            assertEquals(
                listOf("seam-wedge-left", "seam-wedge-right", "rider-1-band"),
                seamLayers(seam, windows[4].second, square).map { it.id }
            )
        }
    }

    @Test
    fun `the riders ride the first of two facing edges, and the two wedges are mirrors of each other`() {
        val rider = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO)
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(rider))
        val layers = seamLayers(seam, windows[4].second, square)
        val left = layers.single { it.id == "seam-wedge-left" }
        val right = layers.single { it.id == "seam-wedge-right" }
        val band = layers.single { it.id == "rider-1-band" }
        val edge = seamLines(seam, windows[4].second, square).first().edge
        assertTrue(band.x >= edge.start.x - 1e-6 && band.x < 0.5 * square.width, "the band lies across the seam and is clipped at the left edge: none of it is outside the window")
        assertEquals(left.height, right.height, 1e-6)
        assertEquals(left.width, right.width, 1e-6)
        assertEquals(0.3 * square.width - WEDGE_BLEED, left.x, 1e-6)
        assertEquals(0.7 * square.width + WEDGE_BLEED, right.x + right.width, 1e-6)
    }

    @Test
    fun `a built document draws the wedge and the riders after the picture and before the logo and the words, and is a valid document`() {
        val brand = migasol

        for (word in listOf(SeamKind.DIAGONAL, SeamKind.ARC)) {
            val template = seamTemplate(sheetSeam(word).copy(discOnSeam = false), circleButton = false)
            assertEquals(emptyList(), templateProblems(template))

            for (format in builtInFormats()) {
                val content = brand.content(brand.products.first(), "en")
                val built = buildDocument(template, format, content, brand.tokens, exampleFonts)
                val document = assertIs<BuildResult.Built>(built, "$word ${format.id}").document
                assertEquals(emptyList(), validateDocument(document), "$word ${format.id}")

                val layers = document.layers
                val seamAt = layers.indices.filter { drawnBySeam(layers[it].slot) }
                val pictureAt = layers.indexOfFirst { it is Layer.Image }
                val logoAt = layers.indexOfFirst { it is Layer.Logo }
                assertTrue(seamAt.isNotEmpty(), "$word ${format.id}")
                assertTrue(seamAt.all { it > pictureAt && it < logoAt }, "$word ${format.id}: $seamAt between $pictureAt and $logoAt")
                assertEquals(layers.map { it.id }.toSet().size, layers.size, "ids are unique")
            }
        }
    }

    @Test
    fun `the circle button is set on the seam at the three sheet sizes that have a disc, and the other two ask for none`() {
        val brand = migasol

        for (word in listOf(SeamKind.DIAGONAL, SeamKind.ARC)) {
            val template = seamTemplate(sheetSeam(word))

            for (id in listOf("social-square", "social-portrait", "social-landscape", "skyscraper", "billboard")) {
                val (format, frame) = allFrames.first { it.first.id == id }
                val document = assertIs<BuildResult.Built>(
                    buildDocument(template, format, brand.content(brand.products.first(), "en"), brand.tokens, exampleFonts)
                ).document
                val button = document.layers.filterIsInstance<Layer.Cta>().single()
                val layout = template.layouts.getValue(aspectClassOf(format.width, format.height))
                val asked = checkNotNull(layout.seam).discOnSeam

                assertEquals(id in listOf("social-square", "social-portrait", "social-landscape"), asked, "$word $id asks for a disc")

                if (asked) {
                    val line = seamLines(layout.seam, layout.hero, frame).first()
                    val center = Vec(button.x + button.width / 2, button.y + button.height / 2)
                    val t = (((center - line.edge.start) dot line.edge.direction) / line.edge.length).coerceIn(0.0, 1.0)
                    val off = hypot(line.point(t).x - center.x, line.point(t).y - center.y)
                    assertTrue(off < 0.5, "$word $id: the button's center is $off px off the seam")
                    assertTrue(button.width in DISC_MIN_PX..DISC_MAX_SIZE * frame.u, "$word $id: the disc is ${button.width} px")
                }
            }
        }
    }

    @Test
    fun `a template without a seam writes no seam key, and a seam with a misplaced rider or four riders is a problem`() {
        for (template in builtInTemplates())
            assertTrue(!Regex("\"seam\"\\s*:").containsMatchIn(encodeTemplate(template)), template.id)

        assertEquals(emptyList(), seamProblems("t", null, 31))
        val bad = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(riderOf(1, RiderShape.ECHO, RiderPlace.ACROSS)))
        assertEquals(listOf("t seam rider 1: a echo cannot take the across side"), seamProblems("t", bad, 0))
        val many = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = (1..4).map { riderOf(minOf(it, 3), RiderShape.BAND, RiderPlace.PHOTO) })
        assertTrue(seamProblems("t", many, 0).any { "at most 3 riders" in it })
        val full = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(riderOf(1, RiderShape.DOTS, RiderPlace.GROUND)))
        assertTrue(seamProblems("t", full, 15).any { "more than 32" in it })
        assertEquals(emptyList(), seamProblems("t", full, 14))
    }
}
