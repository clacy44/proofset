package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.Format
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min

private const val SHEET_WIDTH = 1500
private const val GAP = 18
private const val LABEL = 34
private const val HEADING = 44
private val paper = Color(0xE9, 0xE6, 0xE0)

/**
 * One creative on a contact sheet: its format, its picture (null when it could not be laid out) and a note under it.
 */
internal class SheetTile(
    val format: Format,
    val image: BufferedImage?,
    val note: String
)
internal class SheetSection(
    val title: String,
    val tiles: List<SheetTile>
)

internal fun writeFlat(path: Path, image: BufferedImage) {
    // The sheets and creatives are opaque: flatten onto white so that viewers that ignore alpha show the same picture.
    val flat = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)
    val g = flat.createGraphics()
    g.color = Color.WHITE
    g.fillRect(0, 0, flat.width, flat.height)
    g.drawImage(image, 0, 0, null)
    g.dispose()
    ImageIO.write(flat, "png", path.toFile())
}

/** Big formats are scaled down to fit a tile; the small banners keep their size so their text can be judged. */
private fun scaleFor(format: Format): Double = if (max(format.width, format.height) > 1000) min(460.0 / format.width, 460.0 / format.height) else 1.0

internal fun contactSheet(title: String, sections: List<SheetSection>): BufferedImage {
    // Shelf packing: tiles go left to right, a new row starts when the next one does not fit.
    class Placed(
        val tile: SheetTile,
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int
    )
    val placed = mutableListOf<Placed>()
    val headings = mutableListOf<Pair<String, Int>>()
    var y = GAP
    for (section in sections) {
        headings += section.title to y
        y += HEADING
        var x = GAP
        var rowHeight = 0
        for (tile in section.tiles.sortedByDescending { tile -> tile.format.height * scaleFor(tile.format) }) {
            val s = scaleFor(tile.format)
            val w = (tile.format.width * s).toInt()
            val h = (tile.format.height * s).toInt()
            if (x + w + GAP > SHEET_WIDTH && x > GAP) {
                x = GAP
                y += rowHeight + LABEL + GAP
                rowHeight = 0
            }
            placed += Placed(tile, x, y, w, h)
            x += w + GAP
            rowHeight = max(rowHeight, h)
        }
        y += rowHeight + LABEL + GAP * 2
    }
    val image = BufferedImage(SHEET_WIDTH, y, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.color = paper
    g.fillRect(0, 0, image.width, image.height)
    g.color = Color(0x22, 0x22, 0x22)
    g.font = Font(Font.SANS_SERIF, Font.BOLD, 22)
    headings.forEach { (text, top) -> g.drawString(text, GAP, top + 28) }
    g.font = Font(Font.SANS_SERIF, Font.PLAIN, 13)
    for (p in placed) {
        if (p.tile.image != null) {
            g.drawImage(downscale(p.tile.image, p.w, p.h), p.x, p.y, null)
            g.color = Color(0, 0, 0, 40)
            g.drawRect(p.x - 1, p.y - 1, p.w + 1, p.h + 1)
        } else {
            g.color = Color(0xC0, 0x30, 0x30)
            g.fillRect(p.x, p.y, p.w, p.h)
        }
        g.color = Color(0x22, 0x22, 0x22)
        g.drawString("${p.tile.format.id}  ${p.tile.format.width} x ${p.tile.format.height}", p.x, p.y + p.h + 15)
        if (p.tile.note.isNotEmpty()) {
            g.color = Color(0xA0, 0x30, 0x20)
            g.drawString(p.tile.note.take((p.w / 7).coerceAtLeast(20)), p.x, p.y + p.h + 30)
        }
    }
    g.dispose()
    return image
}

private const val REFERENCE_WIDTH = 620

/**
 * [sheet] with the reference picture [reference] beside it, on the left at the top, scaled to [REFERENCE_WIDTH] px
 * wide, so that the one image shows a system's reference and the system's own creatives at every size. The reference is
 * only drawn: it is a third party's picture and is never copied into the project.
 */
internal fun withReference(
    sheet: BufferedImage,
    reference: BufferedImage?,
    label: String = "reference"
): BufferedImage {
    if (reference == null) return sheet
    val height = (reference.height * REFERENCE_WIDTH.toDouble() / reference.width).toInt()
    val image = BufferedImage(
        GAP + REFERENCE_WIDTH + sheet.width,
        max(sheet.height, GAP + HEADING + height + GAP),
        BufferedImage.TYPE_INT_RGB
    )
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.color = paper
    g.fillRect(0, 0, image.width, image.height)
    g.color = Color(0x22, 0x22, 0x22)
    g.font = Font(Font.SANS_SERIF, Font.BOLD, 22)
    g.drawString(label, GAP, GAP + 28)
    g.drawImage(downscale(reference, REFERENCE_WIDTH, height), GAP / 2, GAP + HEADING, null)
    g.drawImage(sheet, GAP + REFERENCE_WIDTH, 0, null)
    g.dispose()
    return image
}

/** Area-averaging in halving steps, then a final bicubic step: the sheets are previews, so they should not alias. */
private fun downscale(source: BufferedImage, w: Int, h: Int): BufferedImage {
    if (source.width == w && source.height == h) return source
    var current = source
    while (current.width / 2 >= w && current.height / 2 >= h) current = resize(
        current,
        current.width / 2,
        current.height / 2
    )
    return resize(current, w, h)
}

private fun resize(source: BufferedImage, w: Int, h: Int): BufferedImage {
    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.drawImage(source, 0, 0, w, h, null)
    g.dispose()
    return out
}
