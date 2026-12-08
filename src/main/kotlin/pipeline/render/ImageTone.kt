package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.ImageTone
import io.github.clacy44.creative.pipeline.document.ToneMode
import java.awt.image.BufferedImage
import java.util.WeakHashMap

/**
 * A tone with its tint colour looked up: what [toned] needs and what the cache of toned pictures is keyed by, with the
 * picture itself.
 */
internal data class ResolvedTone(
    val mode: ToneMode,
    val tint: Int,
    val amount: Int
)

/**
 * The tone of [tone] against the brand's colours; null for a picture that keeps its colours. A tinted tone without a
 * tint colour reads as mono.
 */
internal fun resolveTone(tone: ImageTone, tokens: BrandTokens): ResolvedTone? = when {
    tone.mode == ToneMode.NONE -> null
    tone.mode == ToneMode.TINTED && tone.tint != null -> ResolvedTone(ToneMode.TINTED, resolveColor(tone.tint, tokens).rgb and 0xFFFFFF, tone.amount.coerceIn(0, 100))
    tone.mode == ToneMode.DEEP -> ResolvedTone(ToneMode.DEEP, 0, 0)
    else -> ResolvedTone(ToneMode.MONO, 0, 0)
}

/**
 * The gamma that [deepLevels] darkens the greys by, and the contrast it then stretches them by around [DEEP_PIVOT] (a
 * grey of 0 to 1).
 */
private const val DEEP_GAMMA = 2.0
private const val DEEP_CONTRAST = 1.4
private const val DEEP_PIVOT = 0.45

/**
 * What each grey of 0 to 255 becomes in a deep tone: the grey raised to [DEEP_GAMMA], then moved away from [DEEP_PIVOT]
 * by [DEEP_CONTRAST], held between black and white.
 */
private val deepLevels: IntArray = IntArray(256) { grey ->
    val dark = Math.pow(grey / 255.0, DEEP_GAMMA)
    (((dark - DEEP_PIVOT) * DEEP_CONTRAST + DEEP_PIVOT) * 255 + 0.5).toInt().coerceIn(0, 255)
}

// Toned copies of pictures, held as long as the picture is: a photograph is toned once however many sizes are drawn
// from it. Weak keys: they go with the picture.
private val tonedCopies = WeakHashMap<BufferedImage, MutableMap<ResolvedTone, BufferedImage>>()

/**
 * [image] in [tone]: every pixel's red, green and blue are its luminance (0.299, 0.587 and 0.114 of them, so a grey
 * stays the same grey), for a deep tone that grey is then darkened and stretched by [deepLevels], and for a tinted tone
 * each is moved towards the tint's channel by the tone's share. Alpha is kept. The copy is cached by picture and tone;
 * a null tone gives [image] itself.
 */
internal fun toned(image: BufferedImage, tone: ResolvedTone?): BufferedImage {
    if (tone == null) return image
    synchronized(tonedCopies) {
        return tonedCopies.getOrPut(image) { mutableMapOf() }.getOrPut(tone) { tonedCopy(image, tone) }
    }
}

private fun tonedCopy(image: BufferedImage, tone: ResolvedTone): BufferedImage {
    val out = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
    val tintRed = tone.tint shr 16 and 0xFF
    val tintGreen = tone.tint shr 8 and 0xFF
    val tintBlue = tone.tint and 0xFF
    val share = if (tone.mode == ToneMode.TINTED) tone.amount else 0
    val deep = tone.mode == ToneMode.DEEP
    fun toward(grey: Int, tint: Int): Int = (grey * (100 - share) + tint * share + 50) / 100
    val row = IntArray(image.width)
    for (y in 0 until image.height) {
        image.getRGB(0, y, image.width, 1, row, 0, image.width)
        for (x in row.indices) {
            val argb = row[x]
            val luminance = ((argb shr 16 and 0xFF) * 299 + (argb shr 8 and 0xFF) * 587 + (argb and 0xFF) * 114 + 500) / 1000
            val grey = if (deep) deepLevels[luminance] else luminance
            row[x] = (argb ushr 24 shl 24) or (toward(grey, tintRed) shl 16) or (toward(grey, tintGreen) shl 8) or toward(grey, tintBlue)
        }
        out.setRGB(0, y, image.width, 1, row, 0, image.width)
    }
    return out
}
