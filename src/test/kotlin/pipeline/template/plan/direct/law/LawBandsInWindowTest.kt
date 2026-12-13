package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_GROUND
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** px: how far a corner of a band may lie outside the window's rectangle before it counts as outside (the rounding of the points). */
private const val OUTSIDE_TOLERANCE = 0.75

/**
 * A band or a ghost of a seam never leaves the photograph window's rectangle, on any side: the window's inner edge is where the
 * words stand, and the proof judges the words at every length of copy within the limits, so no step of the ladder can promise the
 * clearance that is settled here by construction (the band lies flush with a straight seam, wholly on the photograph's side, and is
 * clipped at the window's edge on a diagonal or an arc seam). Measured on every reference direction of the law sheets (the single
 * photograph and the cut-out product) at every built-in size, as the studio builds a directed plan.
 */
@Tag("slow")
class LawBandsInWindowTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val photograph = brand.content(product, "en").copy(heroSubject = facts.heroSubject())
    private val cutout = splitExamples.first().content("en")

    private class Cell(
        val label: String,
        val bands: List<Layer.Shape>,
        val window: Box,
        val outlineTold: Boolean
    )

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private fun boxOf(layer: Layer.Shape): Box = Box(layer.x, layer.y, layer.width, layer.height)

    private fun pointsOf(layer: Layer.Shape): List<Pair<Double, Double>> =
        layer.points.orEmpty().map { (layer.x + it.x * layer.width) to (layer.y + it.y * layer.height) }

    private fun outside(points: List<Pair<Double, Double>>, window: Box): Double =
        points.maxOf { (x, y) -> maxOf(window.x - x, x - (window.x + window.width), window.y - y, y - (window.y + window.height)) }

    private val cells: List<Cell> by lazy {
        val formats = builtInFormats()

        referenceDirections.flatMap { reference ->
            val answer = reference.answer
            val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan

            listOf("photograph" to photograph, "cutout" to cutout).flatMap { (kind, content) ->
                val pictures = if (kind == "cutout") cutoutPictures(content) else listOf(LabeledFacts("product 1", "hero/" + product.id, facts))
                val corrected = mendPlan(expanded).plan
                val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "law-${reference.file}"), reference.file).value
                val meter = lawWordsMeter(formats, exampleLocales.associateWith { content }, brand.tokens, exampleFonts, pictures)
                val template = fitLawWords(AcceptedPlan(corrected, first), meter).accepted.template

                formats.map { format ->
                    val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, brand.tokens, exampleFonts), "${reference.file} ${format.id}")
                    val layers = built.document.layers
                    val window = layers.filterIsInstance<Layer.Image>().first { it.slot in PICTURE_WINDOW_SLOTS && it.visible }
                    val bands = layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-\\d+-(band|ghost|outline)(-\\d+)?").matches(it.slot.orEmpty()) }

                    val notes = listOfNotNull(built.document.origin?.outlineNote, built.document.origin?.deviceNote)

                    Cell("${reference.file} ${format.id} ${aspectClassOf(format)} $kind", bands, layerBox(window), notes.any { "outline" in it })
                }
            }
        }
    }

    @Test
    fun `no band and no ghost of a seam leaves the photograph window's rectangle, at any size`() {
        val drawn = cells.filter { it.bands.isNotEmpty() }

        assertTrue(drawn.size > 20, "positive control: bands and ghosts are drawn in ${drawn.size} of ${cells.size} cells")
        // A line is drawn only where it can be shown to read and clear of the product, so an outline stays in no cell; each one that is planned is taken out and told.
        assertTrue(cells.any { it.outlineTold }, "positive control: an outline is planned in some cell and taken out with a sentence")

        for (cell in drawn)
            for (band in cell.bands)
                assertTrue(outside(pointsOf(band), cell.window) <= OUTSIDE_TOLERANCE, "${cell.label}: ${band.slot} lies outside the window")
    }

    @Test
    fun `the check sees a band moved by BAND_ON_GROUND of its thickness across the window's edge, the share it once lay on the ground`() {
        val bands = cells.flatMap { cell -> cell.bands.filter { it.slot.orEmpty().endsWith("-band") }.map { cell to it } }
        var found = 0

        for ((cell, band) in bands) {
            val slide = BAND_ON_GROUND * minOf(band.width, band.height)
            val moved = listOf(slide to 0.0, -slide to 0.0, 0.0 to slide, 0.0 to -slide).map { (dx, dy) ->
                pointsOf(band).map { (x, y) -> x + dx to y + dy }
            }

            if (moved.any { outside(it, cell.window) > OUTSIDE_TOLERANCE })
                found++
        }

        assertTrue(bands.isNotEmpty() && found > bands.size / 2, "positive control: a band moved by its old share on the ground is found outside the window in $found of ${bands.size} bands")
    }
}
