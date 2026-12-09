package io.github.clacy44.creative.studio.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

// The page's own icon (studio-web/index.html, the data-URL SVG): a red ring and four dark ticks on a 32-unit square. A
// test reads the page and checks that these are its numbers.
const val MARK_VIEW_BOX = 32.0
const val MARK_CENTER = 16.0
const val MARK_RADIUS = 9.0
const val MARK_STROKE_WIDTH = 2.4
const val MARK_RING_COLOR = 0xe4412b
const val MARK_TICK_COLOR = 0x1a1713

/** The four ticks as SVG path data: each is "M x y" followed by "v length" or "h length". */
const val MARK_TICKS = "M16 3v7M16 22v7M3 16h7M22 16h7"

/**
 * The page's paper color (studio-web/src/app/theme.css, --paper): the mark sits on it so that it reads on a dark
 * taskbar.
 */
const val MARK_PAPER_COLOR = 0xf3eee4
private const val PAPER_CORNER_RADIUS = 7.0

/** The sizes the window's icon and the .ico hold. */
val markSizes: List<Int> = listOf(16, 32, 48, 256)

private val tickPattern = Regex("""M(-?[\d.]+) (-?[\d.]+)([vh])(-?[\d.]+)""")

/** The ticks of [MARK_TICKS] as line segments. */
private fun tickLines(): List<Line2D> = tickPattern
    .findAll(MARK_TICKS)
    .map { match ->
        val (x, y, direction, length) = match.destructured
        val x1 = x.toDouble()
        val y1 = y.toDouble()

        if (direction == "v") {
            Line2D.Double(x1, y1, x1, y1 + length.toDouble())
        } else {
            Line2D.Double(x1, y1, x1 + length.toDouble(), y1)
        }
    }
    .toList()

/** The mark as a [size] x [size] picture, as PNG bytes. */
fun markPng(size: Int): ByteArray {
    val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()

    try {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        graphics.scale(size / MARK_VIEW_BOX, size / MARK_VIEW_BOX)

        val corner = PAPER_CORNER_RADIUS * 2
        graphics.color = Color(MARK_PAPER_COLOR)
        graphics.fill(RoundRectangle2D.Double(0.0, 0.0, MARK_VIEW_BOX, MARK_VIEW_BOX, corner, corner))

        val ringStart = MARK_CENTER - MARK_RADIUS
        val ringSize = MARK_RADIUS * 2
        graphics.stroke = BasicStroke(MARK_STROKE_WIDTH.toFloat())
        graphics.color = Color(MARK_RING_COLOR)
        graphics.draw(Ellipse2D.Double(ringStart, ringStart, ringSize, ringSize))

        graphics.stroke = BasicStroke(MARK_STROKE_WIDTH.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        graphics.color = Color(MARK_TICK_COLOR)
        tickLines().forEach { graphics.draw(it) }
    } finally {
        graphics.dispose()
    }

    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

private const val ICO_HEADER_BYTES = 6
private const val ICO_ENTRY_BYTES = 16

/**
 * A Windows .ico holding the mark at each of [sizes] (at most 256), each picture stored as PNG, which Windows reads
 * from Vista on.
 */
fun markIco(sizes: List<Int> = markSizes): ByteArray {
    require(sizes.isNotEmpty() && sizes.all { it in 1..256 }) { "an icon holds pictures of 1 to 256 pixels" }

    val pictures = sizes.map(::markPng)
    val out = ByteBuffer
        .allocate(ICO_HEADER_BYTES + ICO_ENTRY_BYTES * sizes.size + pictures.sumOf { it.size })
        .order(ByteOrder.LITTLE_ENDIAN)
    // reserved, type 1 = icon, count
    out
        .putShort(0)
        .putShort(1)
        .putShort(sizes.size.toShort())

    var offset = ICO_HEADER_BYTES + ICO_ENTRY_BYTES * sizes.size
    sizes.forEachIndexed { i, size ->
        val dimension = (if (size == 256) 0 else size).toByte() // 0 means 256
        // width, height, palette size, reserved
        out
            .put(dimension)
            .put(dimension)
            .put(0)
            .put(0)
        out.putShort(1).putShort(32) // color planes, bits per pixel
        out.putInt(pictures[i].size).putInt(offset)
        offset += pictures[i].size
    }

    pictures.forEach { out.put(it) }

    return out.array()
}
