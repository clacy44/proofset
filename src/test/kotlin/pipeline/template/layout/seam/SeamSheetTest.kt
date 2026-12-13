package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Where the pictures are written (the tests run from the repository root). */
private val sheetFolder = File("build/seam-sheets")

/** The longest side, in pixels, a size is drawn at on a sheet (a size smaller than that is drawn at its own size). */
private const val SHEET_SIDE = 700

/** The space around each size on a sheet, in pixels. */
private const val SHEET_PAD = 24

/** The sizes on a sheet in one row. */
private const val SHEET_COLUMNS = 3

/** The height of one line of a caption, in pixels. */
private const val CAPTION_LINE = 19

/**
 * The seam, drawn: a diagonal seam at 24 degrees and an arc seam, each with a band on the photograph's side and, where the
 * size is large enough, the circle button on it, built by the layout engine and rendered by the product's own renderer at
 * the six sizes of the P1 matrix, for one photograph with a located subject (the can, and a second photograph whose
 * subject is small) and for the cut-out product, to files for a person to look at:
 * build/seam-sheets/seam-<diagonal or arc>-<photo, small or cutout>.png, and, for the arc, a second sheet of each of the
 * photograph and the cut-out that carries an echo as well (seam-arc-photo-echo.png, seam-arc-cutout-echo.png). Under each
 * size is the cover check's own output for that build and what the seam drew, which is also written to
 * build/seam-sheets/seam-sheet-proof.txt. A last sheet is the positive control: the diagonal photograph built with no
 * located subject, as the first sheets were. No sheet carries an outline.
 */
class SeamSheetTest {
    @Test
    fun `the sheets of the diagonal and the arc seam are drawn at six sizes with the cover check's verdict under each`() {
        sheetFolder.mkdirs()
        val proof = StringBuilder()
        val shapes = listOf("diagonal" to SeamKind.DIAGONAL, "arc" to SeamKind.ARC)

        for (set in PictureSet.entries)
            for ((word, shape) in shapes)
                writeSheet("seam-$word-${set.word}", matrixFormats.map { SeamCell(set, shape, it) }, proof)

        for (set in listOf(PictureSet.PHOTO, PictureSet.CUTOUT))
            writeSheet("seam-arc-${set.word}-echo", matrixFormats.map { SeamCell(set, SeamKind.ARC, it, echo = true) }, proof)

        val square = matrixFormats.single { it.id == "social-square" }
        val control = SeamCell(PictureSet.PHOTO, SeamKind.DIAGONAL, square, located = false)
        writeSheet("seam-diagonal-photo-control", listOf(control), proof)

        val text = File(sheetFolder, "seam-sheet-proof.txt")
        text.writeText(proof.toString())
        assertTrue(text.length() > 0)
    }

    /** Writes the sheet of [cells] to [name].png, and adds their captions to [proof]. */
    private fun writeSheet(name: String, cells: List<SeamCell>, proof: StringBuilder) {
        for (cell in cells) {
            val slots = seamSlots(cell.document)
            val wedges = slots.filter { it.startsWith("seam-wedge-") }
            val riders = slots.filter { it.startsWith("rider-") }

            assertEquals(slots.filter { it in wedges } + riders, slots, "${cell.label}: the wedge is drawn before the riders")
            assertTrue(riders.all { it.startsWith("rider-1-band") || it.startsWith("rider-2-echo-") }, "${cell.label}: no outline $riders")

            // No shape needs more than a polygon holds: none is at the limit, where the outline would have been thinned.
            val shapes = cell.document.layers.filterIsInstance<Layer.Shape>().filter { drawnBySeam(it.slot) }

            for (shape in shapes)
                assertTrue(shape.points.size < MAX_POLYGON_POINTS, "${cell.label} ${shape.id}: ${shape.points.size} points")
        }

        val image = sheetOf(cells)
        val file = File(sheetFolder, "$name.png")
        assertTrue(ImageIO.write(image, "png", file), "$name written")
        assertTrue(file.length() > 5_000, "$name is a picture")

        proof.appendLine("== $name.png")

        for (cell in cells) {
            proof.appendLine(cell.label)
            captionOf(cell).forEach { proof.appendLine("  $it") }
        }

        proof.appendLine()
    }

    /** The sheet: each cell rendered by the product's own renderer at its own size, scaled to [SHEET_SIDE], captioned. */
    private fun sheetOf(cells: List<SeamCell>): BufferedImage {
        val scratch = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()
        scratch.font = Font(Font.SANS_SERIF, Font.PLAIN, 14)
        val metrics = scratch.fontMetrics
        scratch.dispose()

        val rendered = cells.map { renderDocument(it.document, cellContext(it.set), 1.0).image }
        val captions = cells.map { cell -> captionOf(cell).flatMap { wrapped(it, SHEET_SIDE) { text -> metrics.stringWidth(text) } } }
        val columns = min(SHEET_COLUMNS, cells.size)
        val rows = (cells.size + columns - 1) / columns
        val shown = rendered.map { min(1.0, SHEET_SIDE.toDouble() / max(it.width, it.height)) * it.height }
        val pictureHeights = (0 until rows).map { row -> cells.indices.filter { it / columns == row }.maxOf { shown[it] }.toInt() }
        val rowHeights = (0 until rows).map { row ->
            val own = cells.indices.filter { it / columns == row }
            pictureHeights[row] + CAPTION_LINE * own.maxOf { captions[it].size } + 3 * SHEET_PAD
        }
        val sheet = BufferedImage(columns * (SHEET_SIDE + 2 * SHEET_PAD), rowHeights.sum(), BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, sheet.width, sheet.height)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 14)

        for (i in cells.indices) {
            val row = i / columns
            val x = (i % columns) * (SHEET_SIDE + 2 * SHEET_PAD) + SHEET_PAD
            val y = rowHeights.take(row).sum() + SHEET_PAD
            drawCell(g, rendered[i], captions[i], x, y, pictureHeights[row])
        }

        g.dispose()

        return sheet
    }

    private fun drawCell(g: Graphics2D, picture: BufferedImage, caption: List<String>, x: Int, y: Int, room: Int) {
        val scale = min(1.0, SHEET_SIDE.toDouble() / max(picture.width, picture.height))
        val width = (picture.width * scale).toInt()
        val height = (picture.height * scale).toInt()

        g.drawImage(picture, x, y, width, height, null)
        g.color = Color.GRAY
        g.drawRect(x, y, width, height)
        g.color = Color.BLACK
        caption.forEachIndexed { line, text -> g.drawString(text, x, y + room + SHEET_PAD + CAPTION_LINE * (line + 1)) }
    }

    /** [text] broken at spaces into lines that are at most [width] wide as [measure] measures them. */
    private fun wrapped(text: String, width: Int, measure: (String) -> Int): List<String> {
        val lines = mutableListOf<String>()
        var line = ""

        for (word in text.split(' ')) {
            val joined = if (line.isEmpty()) word else "$line $word"

            if (line.isNotEmpty() && measure(joined) > width) {
                lines += line
                line = word
            } else
                line = joined
        }

        lines += line

        return lines
    }
}
