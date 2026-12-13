package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The seams of the matrix: the diagonal at 24 degrees rising at the start, and the arc 12 percent deep bulging in. */
private val matrixSeams = listOf(SeamKind.DIAGONAL, SeamKind.ARC)

/**
 * The pictures of the matrix: the photograph as a pack shot, as a located scene, a second photograph whose subject is
 * small, and the cut-out product.
 */
private val matrixPictures = listOf(
    PictureSet.PHOTO to false,
    PictureSet.PHOTO to true,
    PictureSet.SMALL to false,
    PictureSet.CUTOUT to false
)

/** What the matrix finds of one cell, by cause. */
private class Faults(val seam: List<String>, val button: List<String>, val ladder: List<String>, val others: List<String>)

/**
 * The seam yields to the product, and no seam layer covers or crosses it in any cell of the matrix of seams, pictures and
 * sizes: by cause. A finding that names a layer of the seam is a failure with no exception; one that names
 * the button is a failure where the disc was placed on the seam and is listed for the ladder (S11) where the disc had no
 * room; one that names neither is the badge's or another layer's and is counted, not failed.
 */
class SeamClearsProductTest {
    private fun faultsOf(cell: SeamCell): Faults {
        val disc = discPlaceOf(cell)
        val seam = mutableListOf<String>()
        val button = mutableListOf<String>()
        val ladder = mutableListOf<String>()
        val others = mutableListOf<String>()
        val measure = cell.measure

        if (measure.covered > 0.0 && causeOfLabel(measure.coveredBy.orEmpty()) == Cause.SEAM)
            seam += "${cell.label}: the largest cover of the product, ${measure.covered}, is by ${measure.coveredBy}"

        for (finding in cell.findings) {
            val named = "${cell.label}: ${finding.sentence}"

            when (causeOf(cell.measure, finding)) {
                Cause.SEAM -> seam += named
                Cause.BUTTON -> when (disc) {
                    DiscPlace.ON_SEAM, DiscPlace.SLID -> button += named
                    DiscPlace.NO_ROOM -> ladder += named
                    else -> others += named
                }
                Cause.OTHER -> others += named
                null -> {}
            }
        }

        return Faults(seam, button, ladder, others)
    }

    @Test
    fun `the matrix has six sizes with one strip, and the seeded photograph has a measured subject`() {
        assertEquals(6, matrixFormats.size)
        assertEquals(1, matrixFormats.count { aspectClassOf(it.width, it.height) == AspectClass.STRIP })
        assertTrue(matrixFormats.all { it in builtInFormats() })
        assertNotNull(heroFacts.subject, "positive control: the seeded hero photograph has a subject")
        assertEquals(PictureKind.PACK_SHOT, heroFacts.kind)

        val small = assertNotNull(cellFacts(PictureSet.SMALL).subject, "the small photograph has a subject")
        val can = checkNotNull(heroFacts.subject)

        val areas = "${small.w * small.h} and ${can.w * can.h}"

        assertTrue(small.w * small.h < can.w * can.h, "the second photograph's subject is the smaller: $areas")
    }

    @Test
    fun `no seam layer covers or crosses the product, and the button does not where the disc was placed, in any cell of the matrix`() {
        val seam = mutableListOf<String>()
        val button = mutableListOf<String>()
        var ladder = 0
        var others = 0
        var cells = 0

        for ((set, scene) in matrixPictures)
            for (shape in matrixSeams)
                for (format in matrixFormats) {
                    val faults = faultsOf(SeamCell(set, shape, format, scene = scene))
                    cells++
                    seam += faults.seam
                    button += faults.button
                    ladder += faults.ladder.size
                    others += faults.others.size
                }

        println("MEASURED $cells cells, $ladder findings of a button with no room (needs the ladder), $others of other layers")
        assertEquals(48, cells)
        assertTrue(seam.isEmpty(), "${seam.size} findings name a layer of the seam:\n" + seam.joinToString("\n"))
        assertTrue(button.isEmpty(), "${button.size} findings name a button the seam placed:\n" + button.joinToString("\n"))
    }

    @Test
    fun `no layer of the seam meets the product's drawn box on a single photograph, in any cell of the matrix`() {
        var checked = 0

        for (set in listOf(PictureSet.PHOTO, PictureSet.SMALL))
            for (shape in matrixSeams)
                for (format in matrixFormats) {
                    val cell = SeamCell(set, shape, format)
                    val hero = cell.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
                    val product = subjectBox(checkNotNull(cellContent(set).heroSubject), layerBox(hero), hero.crop)
                    val box = Area(Rectangle2D.Double(product.x, product.y, product.width, product.height))

                    for (layer in cell.document.layers.filterIsInstance<Layer.Shape>().filter { drawnBySeam(it.slot) }) {
                        val area = Area(shapePath(layer.shape, layerBox(layer), layer.cornerRadius, layer.points))
                        area.intersect(box)

                        assertTrue(area.isEmpty, "${cell.label}: ${layer.slot} meets the product")
                        checked++
                    }
                }

        assertTrue(checked > 20, "checked $checked layers")
    }

    @Test
    fun `positive control, the planned seam of the same cells meets the product's drawn box in some single-photograph cell`() {
        var meeting = 0

        for (set in listOf(PictureSet.PHOTO, PictureSet.SMALL))
            for (shape in matrixSeams)
                for (format in matrixFormats) {
                    val cell = SeamCell(set, shape, format, located = false)
                    val hero = cell.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
                    val product = subjectBox(subjectOf(cellFacts(set)), layerBox(hero), hero.crop)
                    val box = Area(Rectangle2D.Double(product.x, product.y, product.width, product.height))

                    for (layer in cell.document.layers.filterIsInstance<Layer.Shape>().filter { drawnBySeam(it.slot) }) {
                        val area = Area(shapePath(layer.shape, layerBox(layer), layer.cornerRadius, layer.points))
                        area.intersect(box)

                        if (!area.isEmpty)
                            meeting++
                    }
                }

        assertTrue(meeting > 0, "positive control: some layer of the planned seam meets the product: $meeting")
    }

    @Test
    fun `positive control, the same cells drawn with the seam as planned have a seam layer over the product`() {
        var asPlanned = 0

        for (set in listOf(PictureSet.PHOTO, PictureSet.SMALL))
            for (shape in matrixSeams)
                for (format in matrixFormats) {
                    val cell = SeamCell(set, shape, format)
                    val (measure, _) = plannedSeamFindings(cell)

                    if (measure.covered > 0.0 && causeOfLabel(measure.coveredBy.orEmpty()) == Cause.SEAM) {
                        asPlanned++

                        assertTrue(faultsOf(cell).seam.isEmpty(), "${cell.label}: clear once the seam yields")
                    }
                }

        assertTrue(asPlanned > 0, "positive control: the planned seam covers some of the product in some cell: $asPlanned")
    }
}
