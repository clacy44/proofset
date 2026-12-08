package io.github.clacy44.creative.studio.store

import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.invalid
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

/** G.3: the largest upload accepted, and the largest picture it may decode to. */
const val MAX_UPLOAD_BYTES = 25L * 1024 * 1024
const val MAX_IMAGE_SIDE = 8192
const val MAX_IMAGE_PIXELS = 40_000_000L

/** The longest side of a library thumbnail, and its JPEG quality. */
const val THUMBNAIL_SIDE = 320
private const val THUMBNAIL_QUALITY = 0.85f

/**
 * The one place that decodes pictures for the studio's own use (uploads, duplicates, generated heroes, library storage,
 * thumbnails, palette suggestion, brand kits): at most [LIMIT] decodes at a time in the whole process, however many
 * requests arrive. A decoded picture of 40 megapixels is about 160 MB, so an unbounded number of them is a way to
 * exhaust the heap. A caller that is on a request thread (or on a thread of the shared compute pool) must not wait for
 * a permit there: it uses [decodingOffThread], which waits as a suspended coroutine, holding no thread, and decodes on
 * the IO dispatcher. [decoding] waits by blocking, for a caller that is already on a thread of its own (the IO
 * dispatcher, a test). Both take permits from the same count. [peak] is the most decodes ever in flight at once (read
 * by the tests).
 */
object ImageGate {
    const val LIMIT = 2
    private val permits = Semaphore(LIMIT)
    private val active = AtomicInteger()
    private val highest = AtomicInteger()

    val peak: Int get() = highest.get()

    fun resetPeak() = highest.set(0)

    private fun <T> counted(block: () -> T): T {
        val now = active.incrementAndGet()
        highest.accumulateAndGet(now, ::maxOf)
        try {
            return block()
        } finally {
            active.decrementAndGet()
        }
    }

    // Blocking wait: called only on Dispatchers.IO or the start thread; coroutines elsewhere use decodingOffThread.
    fun <T> decoding(block: () -> T): T {
        runBlocking { permits.acquire() }
        try {
            return counted(block)
        } finally {
            permits.release()
        }
    }

    /** Waits for a permit without holding a thread, then runs [block] on the IO dispatcher. */
    suspend fun <T> decodingOffThread(block: () -> T): T {
        permits.acquire()
        try {
            return withContext(Dispatchers.IO) { counted(block) }
        } finally {
            permits.release()
        }
    }
}

/** A picture that passed every upload rule: bytes as given, the type decided from them, and its size. */
class InspectedImage(
    val bytes: ByteArray,
    val mediaType: String, // image/png or image/jpeg
    val width: Int,
    val height: Int,
    val hasAlpha: Boolean,
    val sha256: String,
    /**
     * The library thumbnail, made from the decoded picture inside the same permit as the decoding (see [ImageGate]).
     */
    val thumbnail: ByteArray
) {
    /** "png" or "jpg": the extension of original.* in the library. */
    val extension: String get() = extensionOf(mediaType)
}

/**
 * "png" for the media type "image/png", else "jpg": the extension of the file a picture of this [mediaType] is kept in.
 */
fun extensionOf(mediaType: String): String = if (mediaType == "image/png") "png" else "jpg"

private fun unsupported(): ApiException =
    ApiException(
        HttpStatusCode.UnsupportedMediaType,
        "unsupported_media",
        "Only PNG and JPEG pictures can be uploaded. SVG, GIF, WebP and other files are not supported."
    )

/**
 * PNG or JPEG by magic bytes alone; null for anything else. The file name and the declared content type are never
 * consulted.
 */
fun sniffMediaType(bytes: ByteArray): String? = when {
    bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
    bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
    else -> null
}

/**
 * Applies the upload rules of G.3 to [bytes]: size at most 25 MB (413 happens while streaming, but is checked here
 * too), type by magic bytes (415), dimensions read with an ImageReader before any decoding and limited to 8192 px a
 * side and 40 megapixels (422), then decoded once to prove the picture is readable (422).
 */
fun inspectImage(bytes: ByteArray): InspectedImage = ImageGate.decoding { inspect(bytes) }

private fun inspect(bytes: ByteArray): InspectedImage {
    if (bytes.size > MAX_UPLOAD_BYTES) throw ApiException(
        HttpStatusCode.PayloadTooLarge,
        "too_large",
        "That file is larger than 25 MB."
    )
    val mediaType = sniffMediaType(bytes) ?: throw unsupported()
    val formatName = if (mediaType == "image/png") "png" else "jpeg"
    val unreadable = "That picture could not be read; it may be damaged or use a color mode the studio does not support."
    ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull { it.formatName.equals(formatName, ignoreCase = true) }
            ?: throw invalid(unreadable, listOf(unreadable))
        try {
            reader.input = input
            val width: Int
            val height: Int
            try {
                width = reader.getWidth(0)
                height = reader.getHeight(0)
            } catch (_: IOException) {
                throw invalid(unreadable, listOf(unreadable))
            } catch (_: RuntimeException) {
                throw invalid(unreadable, listOf(unreadable))
            }
            if (width < 1 || height < 1 || width > MAX_IMAGE_SIDE || height > MAX_IMAGE_SIDE || width.toLong() * height > MAX_IMAGE_PIXELS) {
                val message = "That picture is $width x $height px; the largest accepted is $MAX_IMAGE_SIDE px on a side and 40 megapixels."
                throw invalid(message, listOf(message))
            }
            val image = try {
                reader.read(0)
            } catch (_: IOException) {
                throw invalid(unreadable, listOf(unreadable))
            } catch (_: RuntimeException) {
                throw invalid(unreadable, listOf(unreadable))
            } ?: throw invalid(unreadable, listOf(unreadable))
            val digest = sha256Hex(bytes)
            return InspectedImage(
                bytes,
                mediaType,
                width,
                height,
                image.colorModel.hasAlpha(),
                digest,
                thumbnailOf(image)
            )
        } finally {
            reader.dispose()
        }
    }
}

/**
 * A JPEG whose longest side is at most [THUMBNAIL_SIDE] px (the picture is never enlarged), quality 0.85. Transparent
 * areas are shown on a light checkerboard so a white logo can still be seen. It takes no permit: the caller already
 * holds one.
 */
private fun thumbnailOf(source: BufferedImage): ByteArray {
    val scale = minOf(1.0, THUMBNAIL_SIDE.toDouble() / max(source.width, source.height))
    val width = max(1, (source.width * scale).roundToInt())
    val height = max(1, (source.height * scale).roundToInt())
    var current = source
    // Halve while the picture is more than twice the target, so reduction averages pixels instead of skipping them.
    while (current.width / 2 >= width && current.height / 2 >= height) {
        current = resample(current, current.width / 2, current.height / 2)
    }
    if (current.width != width || current.height != height) current = resample(current, width, height)
    val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g = canvas.createGraphics()
    try {
        if (current.colorModel.hasAlpha()) {
            val light = Color(0xF4, 0xF4, 0xF4)
            val dark = Color(0xC8, 0xC8, 0xC8)
            val square = 8
            for (y in 0 until height step square) {
                for (x in 0 until width step square) {
                    g.color = if (((x / square) + (y / square)) % 2 == 0) light else dark
                    g.fillRect(x, y, square, square)
                }
            }
        }
        g.drawImage(current, 0, 0, null)
    } finally {
        g.dispose()
    }
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    try {
        val params = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = THUMBNAIL_QUALITY
        }
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(canvas, null, null), params)
        }
        return out.toByteArray()
    } finally {
        writer.dispose()
    }
}

private fun resample(source: BufferedImage, width: Int, height: Int): BufferedImage {
    val type = if (source.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
    val target = BufferedImage(width, height, type)
    val g = target.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(source, 0, 0, width, height, null)
    } finally {
        g.dispose()
    }
    return target
}

/**
 * A file name as shown to people: control characters and any folder part removed, at most 120 characters, never empty.
 */
fun displayName(raw: String?): String {
    val base = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
    val cleaned = base.filterNot { Character.isISOControl(it) }.trim().take(120).trim()
    return cleaned.ifEmpty { "upload" }
}
