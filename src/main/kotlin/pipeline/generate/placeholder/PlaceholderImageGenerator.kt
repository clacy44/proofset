package io.github.clacy44.creative.pipeline.generate.placeholder

import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val STRIPE_SPACING = 120
private const val STRIPE_WIDTH = 30f

/**
 * An offline generator for runs without an API key: a gradient with stripes, so it is never mistaken for a photograph.
 */
class PlaceholderImageGenerator : ImageGenerator {
    override val id = "placeholder"
    override val isPlaceholder = true

    /**
     * Draws the same picture for the same [prompt] and [ratio], at exactly the ratio's pixel size. The drawing is CPU
     * work, so it runs on the compute pool whatever thread the caller is on; the PNG encode runs on the IO pool,
     * because ImageIO may write through a temporary file.
     */
    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray =
        withContext(Dispatchers.Default) {
            val width = ratio.width
            val height = ratio.height
            // mod, not %, keeps the hue positive for a negative hash.
            val hue = prompt.hashCode().mod(360) / 360f
            // A light color fading to a darker one of a neighboring hue.
            val from = Color.getHSBColor(hue, 0.6f, 0.9f)
            val to = Color.getHSBColor((hue + 0.15f) % 1f, 0.7f, 0.5f)

            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val g = image.createGraphics()
            g.paint = GradientPaint(0f, 0f, from, width.toFloat(), height.toFloat(), to)
            g.fillRect(0, 0, width, height)
            g.color = Color(255, 255, 255, 40)
            g.stroke = BasicStroke(STRIPE_WIDTH)
            // Each stripe falls at 45 degrees down-left from the top edge; starts up to width + height reach the
            // bottom-right corner.
            for (x in 0 until width + height step STRIPE_SPACING) {
                g.drawLine(x, 0, x - height, height)
            }
            g.dispose()

            // The encoder cannot be interrupted, so this is the last point where a cancelled caller stops the work.
            ensureActive()
            withContext(Dispatchers.IO) {
                val png = ByteArrayOutputStream()
                ImageIO.write(image, "png", png)
                png.toByteArray()
            }
        }
}
