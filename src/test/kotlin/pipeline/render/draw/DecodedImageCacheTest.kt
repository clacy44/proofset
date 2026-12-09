package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.rgbAt
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private fun image(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)

class DecodedImageCacheTest {
    @Test
    fun `a loaded image is kept and loaded once`() {
        val cache = DecodedImageCache()
        var loads = 0
        val first = cache.get("a") { loads++; image(10, 10) }
        val second = cache.get("a") { loads++; image(10, 10) }
        assertSame(first, second)
        assertEquals(1, loads)
    }

    @Test
    fun `a missing image is not cached`() {
        val cache = DecodedImageCache()
        var loads = 0
        assertNull(cache.get("a") { loads++; null })
        assertNull(cache.get("a") { loads++; null })
        assertEquals(2, loads)
    }

    @Test
    fun `the least recently used image goes first when the pixel budget is spent`() {
        val cache = DecodedImageCache(maxPixels = 250)
        cache.get("a") { image(10, 10) }
        cache.get("b") { image(10, 10) }
        cache.get("a") { image(10, 10) } // a is now newer than b
        cache.get("c") { image(10, 10) }
        var reloaded = 0
        cache.get("a") { reloaded++; image(10, 10) }
        assertEquals(0, reloaded, "a was kept")
        cache.get("b") { reloaded++; image(10, 10) }
        assertEquals(1, reloaded, "b was evicted")
    }

    @Test
    fun `one image bigger than the budget is still returned`() {
        val cache = DecodedImageCache(maxPixels = 10)
        assertNotNull(cache.get("big") { image(100, 100) })
    }

    @Test
    fun `invalidate forces a reload`() {
        val cache = DecodedImageCache()
        var loads = 0
        cache.get("a") { loads++; image(4, 4) }
        cache.invalidate("a")
        cache.get("a") { loads++; image(4, 4) }
        assertEquals(2, loads)
    }

    @Test
    fun `a source over 4096 px on its longest side is downscaled once when decoded`() {
        val big = image(6000, 3000)
        val bytes = ByteArrayOutputStream().also { ImageIO.write(big, "png", it) }.toByteArray()
        val decoded = assertNotNull(DecodedImageCache.decode(bytes))
        assertEquals(4096, decoded.width)
        assertEquals(2048, decoded.height)
        assertNull(DecodedImageCache.decode(byteArrayOf(1, 2, 3)))
        val cached = DecodedImageCache().get("big") { big }!!
        assertTrue(cached.width <= 4096)
    }

    @Test
    fun `a large photograph drawn small is averaged, not sampled`() {
        // A one-pixel checkerboard drawn at a quarter of its size must come out gray, not black and white.
        val checker = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)

        for (y in 0 until 512)
            for (x in 0 until 512)
                checker.setRGB(x, y, if ((x + y) % 2 == 0) 0xFFFFFF else 0x000000)

        val ctx = migasolContext({ checker })
        val out = renderDocument(doc(128, 128, imageLayer("c", "any", 0.0, 0.0, 128.0, 128.0)), ctx).image
        val gray = out.rgbAt(64, 64)
        assertTrue(gray.red in 100..155, "average of black and white, got ${gray.red}")
    }
}
