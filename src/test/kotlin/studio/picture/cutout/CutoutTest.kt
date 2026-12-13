package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CutoutTest {
    private fun picture(path: String): BufferedImage = ImageIO.read(Path.of(path).toFile())

    private fun BufferedImage.alphaAt(x: Int, y: Int) = getRGB(x, y) ushr 24

    private fun block(image: BufferedImage, x: Int, y: Int, width: Int, height: Int, color: Int) {
        val g = image.createGraphics()
        g.color = Color(color)
        g.fillRect(x, y, width, height)
        g.dispose()
    }

    private fun flat(width: Int, height: Int, color: Int): BufferedImage =
        BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).also { block(it, 0, 0, width, height, color) }

    @Test
    fun `the seeded pack shot is cut out whole, its cream face opaque, its ground and floor shadow gone, and the plate holds no product`() {
        val source = picture("examples/migasol/assets/hot-cake-mix/reference.png")
        val result = assertIs<CutOutcome.CutOut>(cutOut(source))
        val facts = result.facts
        assertEquals(1254, facts.canvasWidth); assertEquals(1254, facts.canvasHeight)
        assertTrue(facts.x in 420..432 && facts.y in 355..366, "the carton stood at ${facts.x}, ${facts.y}")
        val ground = Color.decode(facts.ground!!)
        assertTrue(
            abs(ground.red - 245) <= 6 && abs(ground.green - 230) <= 6 && abs(ground.blue - 216) <= 6,
            "ground ${facts.ground}"
        )

        val cut = result.cutout
        assertEquals(BufferedImage.TYPE_INT_ARGB, cut.type)
        // The canvas corners lie outside the trimmed picture, and so does everything round the carton; the picture's
        // own corners are transparent too.
        assertTrue(facts.x + cut.width < facts.canvasWidth && facts.y + cut.height < facts.canvasHeight)

        for ((x, y) in listOf(0 to 0, cut.width - 1 to 0, 0 to cut.height - 1, cut.width - 1 to cut.height - 1))
            assertEquals(0, cut.alphaAt(x, y), "corner $x, $y")

        // The cream face, the light line inside the top band and the brown at the foot are the product and stay opaque.
        for ((x, y) in listOf(500 to 420, 500 to 376, 627 to 1060))
            assertEquals(255, cut.alphaAt(x - facts.x, y - facts.y), "product at $x, $y")

        // The ground between the carton and the picture's edge, and the floor shadow under it, are gone: nothing is
        // drawn below the carton's foot.
        assertTrue(cut.height < 730, "the cut-out is as tall as the carton, ${cut.height}")

        val plate = assertIs<BufferedImage>(result.plate)
        assertEquals(source.width, plate.width); assertEquals(source.height, plate.height)

        for ((x, y) in listOf(627 to 540, 627 to 760, 627 to 1040, 440 to 700, 810 to 700)) {
            val c = Color(plate.getRGB(x, y))
            assertTrue(
                abs(c.red - ground.red) <= 12 && abs(c.green - ground.green) <= 12 && abs(c.blue - ground.blue) <= 14,
                "the plate at $x, $y is ${c.red},${c.green},${c.blue}, not the ground"
            )
        }
    }

    @Test
    fun `a light product on a key color keeps its whole edge`() {
        val image = flat(512, 512, 0x00B140)
        block(image, 196, 156, 120, 200, 0xFFFFFF)
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(194, result.facts.x); assertEquals(154, result.facts.y)
        assertEquals(124, result.cutout.width); assertEquals(204, result.cutout.height)
        assertEquals(255, result.cutout.alphaAt(2, 2)); assertEquals(255, result.cutout.alphaAt(121, 201))
    }

    /**
     * A 120 x 200 block on [key]: a 3 px rim of [rim], a body of [body], a lower band of [band] and a 20 x 20 orange
     * dot; cut out, with its trim offset 194, 154.
     */
    private fun keyedBlock(key: Int, body: Int, rim: Int, band: Int): CutOutcome.CutOut {
        val image = flat(512, 512, key)
        block(image, 196, 156, 120, 200, rim)
        block(image, 199, 159, 114, 194, body)
        block(image, 199, 321, 114, 32, band)
        block(image, 246, 230, 20, 20, 0xFF8C00)
        return assertIs<CutOutcome.CutOut>(cutOut(image))
    }

    private fun CutOutcome.CutOut.pixel(x: Int, y: Int) = cutout.getRGB(x - facts.x, y - facts.y)

    private fun CutOutcome.CutOut.kept(): List<Int> = (0 until cutout.height)
        .flatMap { y -> (0 until cutout.width).map { x -> cutout.getRGB(x, y) } }
        .filter { (it ushr 24) > 0 }

    private fun red(p: Int) = (p shr 16) and 0xFF
    private fun green(p: Int) = (p shr 8) and 0xFF
    private fun blue(p: Int) = p and 0xFF

    @Test
    fun `a product cut from a magenta key keeps no pixel that leans to magenta, and an orange on it is unchanged`() {
        val result = keyedBlock(key = 0xE6007E, body = 0x285A64, rim = 0x872D71, band = 0xAA6EA0)
        val kept = result.kept()
        assertTrue(kept.isNotEmpty())
        assertTrue(kept.all { !(red(it) > green(it) && blue(it) > green(it)) }, "a kept pixel still leans to magenta")
        assertTrue(result.pixel(197, 250) ushr 24 in 120..136, "the rim is half key, so it is half transparent")
        assertEquals(0x285A64, result.pixel(197, 250) and 0xFFFFFF, "and what is left of it has the body's color")
        assertEquals(0x6E6E7F, result.pixel(250, 340) and 0xFFFFFF, "the lower band lost it too")
        assertEquals(0x285A64, result.pixel(230, 200) and 0xFFFFFF, "the body is not the key's hue and is unchanged")
        assertEquals(0xFF8C00, result.pixel(256, 240) and 0xFFFFFF, "an orange is unchanged")
    }

    @Test
    fun `a product cut from a green key keeps no pixel that leans to green, and an orange on it is unchanged`() {
        val result = keyedBlock(key = 0x00B140, body = 0xC8283C, rim = 0x646C3E, band = 0x50C85A)
        val kept = result.kept()
        assertTrue(kept.isNotEmpty())
        assertTrue(kept.all { green(it) <= maxOf(red(it), blue(it)) }, "a kept pixel still leans to green")
        assertTrue(result.pixel(197, 250) ushr 24 in 120..136)
        assertEquals(0xC8283C, result.pixel(197, 250) and 0xFFFFFF)
        assertEquals(0x505A5A, result.pixel(250, 340) and 0xFFFFFF)
        assertEquals(0xC8283C, result.pixel(230, 200) and 0xFFFFFF)
        assertEquals(0xFF8C00, result.pixel(256, 240) and 0xFFFFFF)
    }

    @Test
    fun `a product cut from a blue key keeps no pixel that leans to blue, and an orange on it is unchanged`() {
        val result = keyedBlock(key = 0x0047BB, body = 0xC87828, rim = 0x645F72, band = 0x5A64AA)
        val kept = result.kept()
        assertTrue(kept.isNotEmpty())
        assertTrue(kept.all { blue(it) <= maxOf(red(it), green(it)) }, "a kept pixel still leans to blue")
        assertTrue(result.pixel(197, 250) ushr 24 in 120..136)
        assertEquals(0xC87828, result.pixel(197, 250) and 0xFFFFFF)
        assertEquals(0x5A6464, result.pixel(250, 340) and 0xFFFFFF)
        assertEquals(0xC87828, result.pixel(230, 200) and 0xFFFFFF)
        assertEquals(0xFF8C00, result.pixel(256, 240) and 0xFFFFFF)
    }

    @Test
    fun `the spill limit of each key family changes only the pixels that lean to its hue, and leaves alpha as it is`() {
        val pixels = intArrayOf(
            0xFF872D71.toInt(),
            0x80AA6EA0.toInt(),
            0xFFFF8C00.toInt(),
            0xFF285A64.toInt(),
            0x00AA6EA0
        )
        limitSpill(pixels, 0xE6007E)
        assertEquals(
            listOf(0xFF2D2D40.toInt(), 0x806E6E7F.toInt(), 0xFFFF8C00.toInt(), 0xFF285A64.toInt(), 0x00AA6EA0),
            pixels.toList(),
            "magenta"
        )
        val green = intArrayOf(0xFF646C3E.toInt(), 0xFF50C85A.toInt(), 0xFFFF8C00.toInt(), 0xFFC8283C.toInt())
        limitSpill(green, 0x00B140)
        assertEquals(
            listOf(0xFF64643E.toInt(), 0xFF505A5A.toInt(), 0xFFFF8C00.toInt(), 0xFFC8283C.toInt()),
            green.toList(),
            "green"
        )
        val blue = intArrayOf(0xFF645F72.toInt(), 0xFF5A64AA.toInt(), 0xFFFF8C00.toInt(), 0xFFC87828.toInt())
        limitSpill(blue, 0x0047BB)
        assertEquals(
            listOf(0xFF645F64.toInt(), 0xFF5A6464.toInt(), 0xFFFF8C00.toInt(), 0xFFC87828.toInt()),
            blue.toList(),
            "blue"
        )
        val cream = intArrayOf(0xFFC83CA0.toInt(), 0xFFD278AA.toInt())
        limitSpill(cream, 0xF5E6D8)
        assertEquals(listOf(0xFFC83CA0.toInt(), 0xFFD278AA.toInt()), cream.toList(), "a cream ground")
        val gray = intArrayOf(0xFFC83CA0.toInt())
        limitSpill(gray, 0x906090)
        assertEquals(listOf(0xFFC83CA0.toInt()), gray.toList(), "a ground that is not saturated")
    }

    @Test
    fun `a product cut from a cream ground is not limited, even where it is pink`() {
        val result = keyedBlock(key = 0xF5E6D8, body = 0xC83CA0, rim = 0xD278AA, band = 0xAA64B4)
        assertEquals(0xD278AA, result.pixel(197, 250) and 0xFFFFFF)
        assertEquals(0xAA64B4, result.pixel(250, 340) and 0xFFFFFF)
        assertEquals(0xC83CA0, result.pixel(230, 200) and 0xFFFFFF)
        assertEquals(0xFF8C00, result.pixel(256, 240) and 0xFFFFFF)
    }

    private val keys = mapOf("magenta" to 0xE6007E, "green" to 0x00B140, "blue" to 0x024DB1)

    /**
     * The key share the cut-out rule defines, worked out here from the pixel's own color: the smallest of (p_i - p_z) / (k_i
     * - k_z) over the channels the key leads z by 64 or more, and 0 when it is negative.
     */
    private fun keyShare(p: Int, key: Int): Double {
        val k = intArrayOf(red(key), green(key), blue(key))
        val c = intArrayOf(red(p), green(p), blue(p))
        val z = k.indices.minByOrNull { k[it] }!!

        return k.indices
            .filter { it != z && k[it] - k[z] >= 64 }
            .minOf { (c[it] - c[z]).toDouble() / (k[it] - k[z]) }
            .coerceAtLeast(0.0)
    }

    /** [key] with [share] of it and the rest [other], channel by channel. */
    private fun mixed(key: Int, other: Int, share: Double): Int =
        listOf(::red, ::green, ::blue).fold(0) { sum, channel -> (sum shl 8) or (share * channel(key) + (1 - share) * channel(other)).roundToInt() }

    @Test
    fun `the ground inside a handle that touches no border is transparent on each key, and the ring and the body round it are kept`() {
        for ((name, key) in keys) {
            val image = flat(512, 512, key)
            block(image, 196, 156, 120, 200, 0xC87828)
            block(image, 316, 200, 60, 100, 0xC87828)
            block(image, 336, 220, 20, 60, key)
            val result = assertIs<CutOutcome.CutOut>(cutOut(image))
            assertEquals(0, result.pixel(346, 250) ushr 24, "$name: the opening")
            assertEquals(0, result.pixel(337, 221) ushr 24, "$name: the corner of the opening")

            for ((x, y) in listOf(326 to 250, 366 to 250, 346 to 210, 346 to 290, 250 to 250, 330 to 205)) {
                assertEquals(255, result.pixel(x, y) ushr 24, "$name: the product at $x, $y")
                assertEquals(0xC87828, result.pixel(x, y) and 0xFFFFFF, "$name: its color at $x, $y")
            }

            assertEquals(194, result.facts.x); assertEquals(154, result.facts.y)
            assertEquals(184, result.cutout.width); assertEquals(204, result.cutout.height)
        }
    }

    @Test
    fun `clear glass over each key is see-through by its key share and leaves no lean to the key`() {
        for ((name, key) in keys) {
            val whiteGlass = mixed(key, 0xFFFFFF, 0.7)
            val grayGlass = mixed(key, 0x808080, 0.6)
            val image = flat(512, 512, key)
            block(image, 196, 156, 120, 200, 0xC87828)
            block(image, 206, 190, 100, 40, whiteGlass)
            block(image, 206, 280, 100, 40, grayGlass)
            val result = assertIs<CutOutcome.CutOut>(cutOut(image))
            val seen = listOf(whiteGlass, grayGlass).map { glass ->
                val s = keyShare(glass, key)
                val expected = 255 * (0.85 - s) / 0.35
                val at = result.pixel(256, if (glass == whiteGlass) 210 else 300)
                assertTrue(
                    abs((at ushr 24) - expected) <= 2,
                    "$name: alpha ${at ushr 24} of a band at share $s, rule says $expected"
                )

                when (name) {
                    "blue" -> assertTrue(blue(at) - maxOf(red(at), green(at)) <= 2, "$name: leans to blue")
                    "green" -> assertTrue(green(at) - maxOf(red(at), blue(at)) <= 2, "$name: leans to green")
                    else -> assertTrue(minOf(red(at), blue(at)) - green(at) <= 2, "$name: leans to magenta")
                }

                at ushr 24
            }
            assertTrue(
                seen[0] in 1..254 && seen[1] in 1..254 && seen[0] < seen[1],
                "$name: the 0.7 band is clearer than the 0.6 band, $seen"
            )
            assertEquals(0xC87828, result.pixel(250, 250) and 0xFFFFFF, "$name: the body between the bands")
            assertEquals(255, result.pixel(250, 250) ushr 24)
        }
    }

    @Test
    fun `a teal accent on a blue key and the metal of a can on magenta keep their alpha and are limited as before`() {
        val blueImage = flat(512, 512, 0x024DB1)
        block(blueImage, 196, 156, 120, 200, 0xC87828)
        block(blueImage, 230, 200, 30, 30, 0x285A64)
        val teal = assertIs<CutOutcome.CutOut>(cutOut(blueImage))
        assertEquals(255, teal.pixel(245, 215) ushr 24)
        assertEquals(0x285A5A, teal.pixel(245, 215) and 0xFFFFFF, "blue is at most the larger of red and green")
        val magentaImage = flat(512, 512, 0xD00074)
        block(magentaImage, 196, 156, 120, 200, 0xC87828)
        block(magentaImage, 230, 200, 30, 30, 0x832C56)
        val metal = assertIs<CutOutcome.CutOut>(cutOut(magentaImage))
        assertEquals(255, metal.pixel(245, 215) ushr 24)
        assertEquals(0x382C2C, metal.pixel(245, 215) and 0xFFFFFF, "limited along the key's own red and blue lead")
    }

    @Test
    fun `a pixel at a key share of two thirds is half see-through and neutral, and the key itself is dropped`() {
        // (60,110,190) on #024DB1: leads over red 50 and 130 against the key's 75 and 175, shares 0.667 and 0.743, so
        // 0.667: alpha 255 * 0.183 / 0.35 = 134, and green and blue lose 50 and 117.
        val pixels = intArrayOf(
            0xFF3C6EBE.toInt(),
            0xFF024DB1.toInt(),
            0xFF285A64.toInt(),
            0xFFC87828.toInt(),
            0x403C6EBE
        )
        removeKeySpill(pixels, 5, 1, 0x024DB1)
        assertEquals(listOf(0x863C3C3C.toInt(), 0, 0xFF285A5A.toInt(), 0xFFC87828.toInt(), 0x223C3C3C), pixels.toList())
    }

    @Test
    fun `the edge inside a handle opening is mended as the outer edge is, so a half-key rim there is half see-through and the product's color`() {
        val key = 0x024DB1
        val image = flat(512, 512, key)
        block(image, 196, 156, 120, 200, 0xC87828)
        block(image, 316, 200, 60, 100, 0xC87828)
        block(image, 335, 219, 22, 62, mixed(key, 0xC87828, 0.5))
        block(image, 336, 220, 20, 60, key)
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        val at = result.pixel(335, 250)
        assertTrue((at ushr 24) in 120..136, "the rim inside the opening has alpha ${at ushr 24}")
        assertEquals(0xC87828, at and 0xFFFFFF, "the rim inside the opening has the product's color")
    }

    @Test
    fun `a band of clear glass at the top of a product with nothing opaque above it is kept, not refused`() {
        val key = 0x024DB1
        val glass = mixed(key, 0xFFFFFF, 0.7)
        val image = flat(512, 512, key)
        block(image, 196, 156, 120, 200, 0xC87828)
        block(image, 196, 116, 120, 40, glass)
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(194, result.facts.x); assertEquals(114, result.facts.y)
        assertEquals(124, result.cutout.width); assertEquals(244, result.cutout.height)
        val expected = 255 * (0.85 - keyShare(glass, key)) / 0.35
        val at = result.pixel(256, 130) ushr 24
        assertTrue(abs(at - expected) <= 2, "the glass band has alpha $at, rule says $expected")
    }

    @Test
    fun `two parts joined only by a thin half-key line are still one thing`() {
        val key = 0x024DB1
        val image = flat(512, 512, key)
        block(image, 196, 156, 120, 200, 0xC87828)
        block(image, 196, 122, 120, 30, 0xC87828)
        block(image, 255, 152, 1, 4, mixed(key, 0xC87828, 0.6))
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(120, result.facts.y)
        assertEquals(238, result.cutout.height)
        assertEquals(255, result.pixel(256, 140) ushr 24)
    }

    @Test
    fun `a speck the opening frees is dropped as a speck`() {
        val key = 0x024DB1
        val image = flat(512, 512, key)
        block(image, 196, 156, 120, 200, 0xC87828)
        block(image, 316, 200, 60, 100, 0xC87828)
        block(image, 336, 220, 20, 60, key)
        block(image, 344, 248, 3, 3, 0xC87828)
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(0, result.pixel(345, 249) ushr 24, "the speck in the opening")
        assertEquals(194, result.facts.x); assertEquals(154, result.facts.y)
        assertEquals(184, result.cutout.width); assertEquals(204, result.cutout.height)
    }

    @Test
    fun `a photograph with a scene is refused with the plain-ground sentence`() {
        assertEquals(CutOutcome.NotCut(NOT_PLAIN), cutOut(picture("examples/larkwell/assets/citrus-sparkling-water/hero.jpg")))
    }

    @Test
    fun `two things of a size on one ground are refused as more than one thing`() {
        val image = flat(400, 400, 0xC8BEAA)
        block(image, 60, 150, 100, 100, 0x1E3C78)
        block(image, 240, 150, 100, 100, 0x1E3C78)
        assertEquals(CutOutcome.NotCut(MANY_THINGS), cutOut(image))
    }

    @Test
    fun `a product whose edge is no further from its ground than the ground varies is refused as lost`() {
        // The ground fades from 101 to 155 across the picture; the block is 157 where the ground beside it is 150, so
        // it is a product to measure but not to follow.
        val image = BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB)

        for (x in 0 until 400) {
            val level = 128 + ((x / 399.0 * 2 - 1) * 27).roundToInt()

            for (y in 0 until 400)
                image.setRGB(x, y, (level shl 16) or (level shl 8) or level)
        }

        block(image, 240, 120, 120, 160, 0x9D9D9D)
        assertEquals(CutOutcome.NotCut(EDGE_LOST), cutOut(image))
    }

    @Test
    fun `a picture that already has transparency is only trimmed, with no ground and no plate`() {
        val image = BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.color = Color(0xFF2200)
        g.fillRect(30, 20, 40, 30)
        g.dispose()
        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(CutoutFacts(100, 100, 28, 18, null), result.facts)
        assertEquals(44, result.cutout.width); assertEquals(34, result.cutout.height)
        assertEquals(255, result.cutout.alphaAt(2, 2)); assertEquals(0, result.cutout.alphaAt(0, 0))
        assertNull(result.plate)
    }
}
