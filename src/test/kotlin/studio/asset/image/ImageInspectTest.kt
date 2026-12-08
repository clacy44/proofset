package io.github.clacy44.creative.studio.asset.image

import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.jpegBytes
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.store.displayName
import io.github.clacy44.creative.studio.store.inspectImage
import io.github.clacy44.creative.studio.store.sniffMediaType
import io.github.clacy44.creative.studio.transparentPng
import io.ktor.http.HttpStatusCode
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageInspectTest {
    @Test
    fun `the type is decided by the first bytes, never by a name`() {
        assertEquals("image/png", sniffMediaType(pngBytes(4, 4)))
        assertEquals("image/jpeg", sniffMediaType(jpegBytes(4, 4)))
        assertNull(sniffMediaType("GIF89a".toByteArray()))
        assertNull(sniffMediaType("<svg/>".toByteArray()))
        assertNull(sniffMediaType(byteArrayOf(0x89.toByte(), 0x50)))
        assertNull(sniffMediaType(ByteArray(0)))
    }

    @Test
    fun `a good picture reports its size, alpha, hash and extension`() {
        val png = inspectImage(transparentPng(40, 20))
        assertEquals("image/png", png.mediaType)
        assertEquals("png", png.extension)
        assertEquals(40, png.width)
        assertEquals(20, png.height)
        assertTrue(png.hasAlpha)
        assertEquals(64, png.sha256.length)
        val jpeg = inspectImage(jpegBytes(30, 30))
        assertEquals("jpg", jpeg.extension)
        assertFalse(jpeg.hasAlpha)
    }

    @Test
    fun `the side limit is 8192 and the area limit 40 megapixels, both before decoding`() {
        inspectImage(pngBytes(8192, 2)) // exactly at the side limit
        val tooWide = assertFailsWith<ApiException> { inspectImage(pngBytes(8193, 2)) }
        assertEquals(HttpStatusCode.UnprocessableEntity, tooWide.status)
        val tooTall = assertFailsWith<ApiException> { inspectImage(pngBytes(2, 10000)) }
        assertEquals(HttpStatusCode.UnprocessableEntity, tooTall.status)
        val tooMany = assertFailsWith<ApiException> { inspectImage(pngBytes(7000, 6000, 0x808080, BufferedImage.TYPE_BYTE_GRAY)) } // 42 MP
        assertEquals(HttpStatusCode.UnprocessableEntity, tooMany.status)
    }

    @Test
    fun `a thumbnail is at most 320 px on its longest side and never larger than the picture`() {
        fun size(image: BufferedImage) = image.width to image.height
        val big = ImageIO.read(ByteArrayInputStream(inspectImage(pngBytes(2000, 1000)).thumbnail))
        assertEquals(320 to 160, size(big))
        val tall = ImageIO.read(ByteArrayInputStream(inspectImage(pngBytes(100, 900)).thumbnail))
        assertEquals(36 to 320, size(tall))
        val tiny = ImageIO.read(ByteArrayInputStream(inspectImage(pngBytes(16, 9)).thumbnail))
        assertEquals(16 to 9, size(tiny))
    }

    @Test
    fun `a display name loses its folders and control characters and is cut to 120 characters`() {
        assertEquals("Pack Shot.png", displayName("C:\\Users\\me\\Pack Shot.png"))
        assertEquals("evil.png", displayName("../../evil.png"))
        assertEquals("ab", displayName("a\u0000\nb"))
        assertEquals("upload", displayName(""))
        assertEquals("upload", displayName(null))
        assertEquals("upload", displayName("  /  "))
        assertEquals(120, displayName("x".repeat(300)).length)
    }
}
