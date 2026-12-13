package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundUnder
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.geom.Area
import kotlin.math.ceil
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val OLD_CELLS = 64.0

private const val OLD_LEAST_CELL = 2.0

private const val OLD_REFINE = 4

/** The cells and quarters the eager walk read. */
private class Visits {
    val boxes = mutableListOf<Box>()
}

/**
 * Reading the ground under the part of a line stops at the first cell or quarter where a photograph shows through, and gives the same answer as reading every cell: the same flag, and
 * (where no photograph shows through) the same colors and steps. The flag of [GroundColors.showsPhotograph] equals that of [GroundColors.under] at every cell and quarter the eager walk visits.
 */
class PartGroundWalkTest {
    /** The ground under [layer] by reading every cell and quarter in full, as a walk that does not stop at the first photograph does. */
    private fun GroundColors.eagerPart(index: Int, layer: Layer.Shape, visits: Visits): GroundUnder {
        val whole = Box(layer.x, layer.y, layer.width, layer.height)
        val longer = max(whole.width, whole.height)
        val step = max(longer / OLD_CELLS, OLD_LEAST_CELL)

        if (layer.shape != ShapeKind.POLYGON || longer <= 2 * step) {
            visits.boxes += whole

            return under(index, whole)
        }

        val area = Area(shapePath(layer.shape, whole, layer.cornerRadius, layer.points))
        val cells = (0 until ceil(whole.height / step).toInt()).flatMap { row ->
            (0 until ceil(whole.width / step).toInt()).map { column -> Box(whole.x + column * step, whole.y + row * step, step, step) }
        }
        val unders = cells.filter { area.intersects(it.x, it.y, it.width, it.height) }.flatMap { eagerSettled(index, it, area, OLD_REFINE, visits) }

        return GroundUnder(unders.flatMap { it.colors }.distinctBy { it.color.rgb }, emptyList(), unders.any { it.photograph })
    }

    private fun GroundColors.eagerSettled(index: Int, cell: Box, area: Area, depth: Int, visits: Visits): List<GroundUnder> {
        val under = under(index, cell)
        visits.boxes += cell

        if (!under.photograph || depth == 0)
            return listOf(under)

        val half = Box(cell.x, cell.y, cell.width / 2, cell.height / 2)
        val quarters = listOf(
            half,
            half.copy(x = half.x + half.width),
            half.copy(y = half.y + half.height),
            half.copy(x = half.x + half.width, y = half.y + half.height)
        )

        return quarters.filter { area.intersects(it.x, it.y, it.width, it.height) }.flatMap { eagerSettled(index, it, area, depth - 1, visits) }
    }

    private var compared = 0

    private var photographCells = 0

    private var plainCells = 0

    private var photographParts = 0

    private var plainParts = 0

    /** Checks the new reading of [layer] at [index] of [ground] against the eager one, and the flag at every cell the eager walk visited. */
    private fun check(where: String, ground: GroundColors, index: Int, layer: Layer.Shape) {
        val visits = Visits()
        val old = ground.eagerPart(index, layer, visits)
        val fresh = ground.underPart(index, layer)

        for (box in visits.boxes) {
            val flag = ground.under(index, box).photograph

            assertEquals(flag, ground.showsPhotograph(index, box), "$where: the flag of a cell at ${box.x}, ${box.y} (${box.width} wide)")
            compared++

            if (flag)
                photographCells++
            else
                plainCells++
        }

        assertEquals(old.photograph, fresh.photograph, "$where: the flag of the part")
        assertEquals(old.photograph, ground.partOnPhotograph(index, layer), "$where: the flag of the part, asked on its own")

        if (old.photograph) {
            photographParts++

            return
        }

        plainParts++
        assertEquals(old.colors.map { it.color.rgb to it.layer }, fresh.colors.map { it.color.rgb to it.layer }, "$where: the colors")
        assertEquals(old.steps.map { it.layer to it.ratio }, fresh.steps.map { it.layer to it.ratio }, "$where: the steps")
    }

    private fun groundOf(layers: List<Layer>): GroundColors {
        val insets = Insets(top = 0.0, right = 0.0, bottom = 0.0, left = 0.0)
        val artboard = Artboard(width = 400, height = 200, background = "#ffffff", safeArea = insets)

        return GroundColors(CreativeDocument(artboard = artboard, layers = layers, origin = null), migasol.tokens)
    }

    private val line = shapeLayer(
        id = "line",
        shape = ShapeKind.POLYGON,
        x = 20.0,
        y = 20.0,
        width = 360.0,
        height = 120.0,
        fill = solid("#000000"),
        points = listOf(Point(0.0, 0.9), Point(0.05, 1.0), Point(1.0, 0.1), Point(0.95, 0.0))
    )

    private val box = shapeLayer(id = "box", shape = ShapeKind.RECT, x = 20.0, y = 20.0, width = 360.0, height = 120.0, fill = solid("#000000"))

    private fun photo(x: Double, width: Double, tone: ImageTone = ImageTone()) =
        imageLayer(id = "photo-$x-$width", asset = "photo", x = x, y = 0.0, width = width, height = 200.0, tone = tone)

    private fun panel(x: Double, width: Double, opacity: Double = 1.0) =
        shapeLayer(id = "panel-$x-$width", shape = ShapeKind.RECT, x = x, y = 0.0, width = width, height = 200.0, fill = solid("#336699"), opacity = opacity)

    @Test
    fun `the part of a polygon reads the same whether a photograph lies under part of it, all of it, none of it, or an opaque panel over it`() {
        val tinted = ImageTone(mode = ToneMode.TINTED, tint = "#112233", amount = 50)
        val cases = mapOf(
            "none" to emptyList(),
            "part" to listOf(photo(0.0, 180.0)),
            "edge" to listOf(photo(0.0, 200.0)),
            "all" to listOf(photo(0.0, 400.0)),
            "tinted" to listOf(photo(0.0, 400.0, tinted)),
            "tinted and plain" to listOf(photo(0.0, 400.0, tinted), photo(100.0, 120.0)),
            "all under an opaque panel" to listOf(photo(0.0, 400.0), panel(0.0, 400.0)),
            "all under half a panel" to listOf(photo(0.0, 400.0), panel(0.0, 210.0)),
            "all under a thin panel" to listOf(photo(0.0, 400.0), panel(0.0, 400.0, opacity = 0.5)),
            "part under a panel over the rest" to listOf(photo(0.0, 180.0), panel(150.0, 120.0)),
            "panel under a photograph" to listOf(panel(0.0, 400.0), photo(50.0, 200.0))
        )

        for ((name, layers) in cases) {
            val ground = groundOf(layers + line)
            check(name, ground, layers.size, line)
            check("$name, rectangle", groundOf(layers + box), layers.size, box)
        }

        println("polygon fixtures: $compared cells compared, $photographCells with a photograph, $plainCells without; $photographParts parts on a photograph, $plainParts not")
        assertTrue(photographCells > 0 && plainCells > 0, "positive control: cells with and without a photograph are compared")
        assertTrue(photographParts > 0 && plainParts > 0, "positive control: parts with and without a photograph are compared")
    }

    private fun seam(kind: SeamKind) = seamOf(
        kind,
        lean = 24.0,
        depth = 0.12,
        bulge = SeamBulgeKind.OUT,
        riders = listOf(
            riderOf(1, RiderShape.ECHO, RiderPlace.PHOTO, thickness = "0.012u", length = 0.6).copy(color = "brand:surface", opacity = 1.0),
            riderOf(2, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = 0.5),
            riderOf(3, RiderShape.ECHO, RiderPlace.GROUND, thickness = "0.012u", length = 0.6)
        )
    )

    private val formats: List<Format> = listOf("billboard", "social-square", "story", "skyscraper").map { id -> builtInFormats().first { it.id == id } }

    @Test
    fun `the part of every shape of a built seam reads the same`() {
        var parts = 0

        for (kind in SeamKind.entries)
            for (set in PictureSet.entries)
                for (format in formats) {
                    val template = seamTemplate(seam(kind), circleButton = false).copy(directed = true)
                    val built = buildDocument(template, format, cellContent(set), migasol.tokens, exampleFonts) as? BuildResult.Built ?: continue
                    val ground = GroundColors(built.document.copy(origin = null), migasol.tokens)

                    for ((index, layer) in built.document.layers.withIndex()) {
                        if (layer is Layer.Shape && layer.visible && layer.slot.orEmpty().startsWith("rider-")) {
                            check("$kind $set ${format.id} #$index", ground, index, layer)
                            parts++
                        }
                    }
                }

        println("built seams: $parts parts, $compared cells compared in all, $photographCells with a photograph, $plainCells without; $photographParts parts on a photograph, $plainParts not")
        assertTrue(parts > 0 && compared > 0, "positive control: parts of built seams are compared")
    }
}
