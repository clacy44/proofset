package io.github.clacy44.creative.pipeline.render.color

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private val sheetFolder: Path = Path.of("build/tone-sheets")
private const val TILE_WIDTH = 420
private const val CAPTION_HEIGHT = 40

/**
 * Draws the scene photographs of the two example brands each three ways, as they are, with the old deep curve and with
 * the new one (build/tone-sheets/deep-before-after.png), for a person to judge by eye. The caption of each tone says what
 * share of its pixels is pure black.
 */
@Tag("slow")
class DeepToneSheetTest {
    private val scenes = listOf(
        "migasol/assets/hot-cake-mix",
        "migasol/assets/maple-style-syrup",
        "larkwell/assets/citrus-sparkling-water",
        "larkwell/assets/sea-salt-dark-chocolate"
    )

    private fun load(scene: String): BufferedImage = ImageIO.read(Path.of("examples/$scene/backdrop.jpg").toFile())

    private fun luminance(argb: Int): Int =
        ((argb shr 16 and 0xFF) * 299 + (argb shr 8 and 0xFF) * 587 + (argb and 0xFF) * 114 + 500) / 1000

    private fun graded(image: BufferedImage, level: (Int) -> Int): BufferedImage {
        val out = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)

        for (y in 0 until image.height)
            for (x in 0 until image.width) {
                val gray = level(luminance(image.getRGB(x, y)))
                out.setRGB(x, y, (gray shl 16) or (gray shl 8) or gray)
            }

        return out
    }

    private fun blackShare(image: BufferedImage): Double {
        var black = 0

        for (y in 0 until image.height) for (x in 0 until image.width) if (image.getRGB(x, y) and 0xFFFFFF == 0) black++

        return black.toDouble() / (image.width * image.height)
    }

    @Test
    fun `each scene photograph is drawn as it is, with the old deep curve and with the new one`() {
        val tiles = scenes.map { scene ->
            val photo = load(scene)
            val tileHeight = TILE_WIDTH * photo.height / photo.width
            val old = graded(photo) { oldDeepLevel(it) }
            val new = graded(photo) { deepLevels[it] }

            Triple(scene, listOf(photo, old, new), tileHeight)
        }
        val captions = listOf("as it is", "old deep", "new deep")
        val rowHeight = tiles.maxOf { it.third } + CAPTION_HEIGHT
        val sheet = BufferedImage(TILE_WIDTH * 3, rowHeight * tiles.size, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, sheet.width, sheet.height)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 14)
        tiles.forEachIndexed { row, (scene, images, tileHeight) ->
            images.forEachIndexed { column, image ->
                val share = if (column == 0) "" else ", black " + "%.1f".format(blackShare(image) * 100) + " percent"
                g.drawImage(image, column * TILE_WIDTH, row * rowHeight, TILE_WIDTH, tileHeight, null)
                g.color = Color.BLACK
                val caption = scene.substringAfterLast('/') + ": " + captions[column] + share
                g.drawString(caption, column * TILE_WIDTH + 6, row * rowHeight + tileHeight + 24)
                println(scene + " " + captions[column] + share)
            }
        }
        g.dispose()
        Files.createDirectories(sheetFolder)
        val file = sheetFolder.resolve("deep-before-after.png")
        assertTrue(ImageIO.write(sheet, "png", file.toFile()), "the sheet is written")
        assertTrue(Files.size(file) > 10_000, "the sheet has pictures in it")
    }
}
