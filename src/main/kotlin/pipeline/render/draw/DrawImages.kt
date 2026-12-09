package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.LayerPlan
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.ResolvedTone
import io.github.clacy44.creative.pipeline.render.color.resolveTone
import io.github.clacy44.creative.pipeline.render.color.toned
import io.github.clacy44.creative.pipeline.render.grow
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.metricsFor
import io.github.clacy44.creative.pipeline.render.shadowSpec
import java.awt.Graphics2D
import java.awt.Shape
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

private const val MAX_SIDE = 4096

/**
 * An LRU of decoded images for an [ImageSource] to keep its pictures in: bounded by pixel count, not by entries,
 * because one 4096 px photograph weighs as much as a hundred thumbnails. Sources over 4096 px on the longest side are
 * downscaled once, when decoded.
 */
class DecodedImageCache(private val maxPixels: Long = 96_000_000) {
    private val entries = LinkedHashMap<String, BufferedImage>(16, 0.75f, true)
    private var pixels = 0L

    /** The cached image for [key], or the one [load] returns (cached unless null). */
    @Synchronized
    fun get(key: String, load: () -> BufferedImage?): BufferedImage? {
        entries[key]?.let { return it }
        val image = load()?.let { limitSize(it) } ?: return null

        entries[key] = image
        pixels += image.width.toLong() * image.height
        evict(keep = key)

        return image
    }

    /** Drops [key], for when the file behind it changed. */
    @Synchronized
    fun invalidate(key: String) {
        entries.remove(key)?.let { pixels -= it.width.toLong() * it.height }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        pixels = 0
    }

    private fun evict(keep: String) {
        val iterator = entries.entries.iterator()
        while (pixels > maxPixels && iterator.hasNext()) {
            val (key, image) = iterator.next()
            if (key == keep) continue

            iterator.remove()
            pixels -= image.width.toLong() * image.height
        }
    }

    companion object {
        /** Decodes PNG, JPEG or GIF bytes; null when they are not an image. */
        fun decode(bytes: ByteArray): BufferedImage? =
            try {
                ImageIO.read(ByteArrayInputStream(bytes))?.let { limitSize(it) }
            } catch (_: IOException) {
                null
            }

        /** Downscales a picture whose longest side is over 4096 px, keeping its shape. */
        fun limitSize(image: BufferedImage): BufferedImage {
            val longest = max(image.width, image.height)
            if (longest <= MAX_SIDE) return image

            val factor = MAX_SIDE.toDouble() / longest
            val width = max(1, (image.width * factor).toInt())
            val height = max(1, (image.height * factor).toInt())

            return reduceTo(image, width, height)
        }
    }
}

private fun isIntegral(box: Box, scale: Double): Boolean =
    listOf(box.x, box.y, box.x + box.width, box.y + box.height).all { abs(it * scale - round(it * scale)) < 1e-6 }

internal fun planImage(layer: Layer.Image, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val mask = layer.mask?.let {
        shapePath(
            kind = it.shape,
            box = box,
            cornerRadius = it.cornerRadius,
            points = it.points
        )
    }
    val edge: Shape = mask ?: Rectangle2D.Double(box.x, box.y, box.width, box.height)

    // The shadow is cast by what the picture draws (spriteImage takes its silhouette from the painted alpha): a CONTAIN
    // picture's own transparency, or the mask or the box where the picture fills them.
    val shadow = shadowSpec(layer.shadow, renderContext)
    val metrics = metricsFor(layer, box.grow(strokeReach(layer.stroke)), shadow)
    val tone = resolveTone(layer.tone, renderContext.tokens)

    return LayerPlan(metrics, shadow) { g, scale ->
        val image = renderContext.images.image(layer.asset)
        val content: (Graphics2D) -> Unit = { target ->
            if (image == null) {
                drawHatch(target, box)
            } else {
                drawFitted(
                    g = target,
                    source = image,
                    layer = layer,
                    box = box,
                    scale = scale,
                    tone = tone
                )
            }
        }

        // A cover image on whole device pixels needs no mask; anything else goes through one so its edge is
        // antialiased.
        if (mask == null && layer.fit == ImageFit.COVER && layer.rotation == 0.0 && isIntegral(box, scale)) {
            val saved = g.clip
            g.clip(Rectangle2D.Double(box.x, box.y, box.width, box.height))
            content(g)
            g.clip = saved
        } else {
            drawThroughMask(
                g = g,
                box = box,
                mask = edge,
                scale = scale,
                content = content
            )
        }

        layer.stroke?.let {
            drawStroke(
                g = g,
                path = edge,
                stroke = it,
                renderContext = renderContext
            )
        }
    }
}

/** Draws [source] in [box] as the layer's fit says, after [tone] is laid on its pixels. */
private fun drawFitted(
    g: Graphics2D,
    source: BufferedImage,
    layer: Layer.Image,
    box: Box,
    scale: Double,
    tone: ResolvedTone?
) {
    val image = toned(source, tone)
    val iw = image.width.toDouble()
    val ih = image.height.toDouble()
    when (layer.fit) {
        ImageFit.COVER -> {
            val part = coverSource(
                iw = iw,
                ih = ih,
                box = box,
                crop = layer.crop
            )
            drawPicture(
                g = g,
                image = image,
                sx = part.x,
                sy = part.y,
                sw = part.width,
                sh = part.height,
                dest = box,
                scale = scale
            )
        }
        ImageFit.CONTAIN -> {
            val dest = contained(iw / ih, box, HAlign.CENTER)
            drawPicture(
                g = g,
                image = image,
                sx = 0.0,
                sy = 0.0,
                sw = iw,
                sh = ih,
                dest = dest,
                scale = scale
            )
        }
    }
}

/**
 * The part of an [iw] x [ih] picture that a COVER image shows in [box], in the picture's own pixels. The picture is
 * scaled to cover the box, then by the crop's zoom; the crop's focus point goes to the center of the box where the
 * picture is large enough; no part of the box may stay empty. The renderer draws exactly this rectangle, and the plan's
 * picture rules (PictureRules.kt) measure with it.
 */
internal fun coverSource(iw: Double, ih: Double, box: Box, crop: Crop): Box {
    val ratio = max(box.width / iw, box.height / ih) * crop.zoom.coerceAtLeast(1.0)
    val sw = box.width / ratio
    val sh = box.height / ratio
    val sx = (crop.focusX * iw - sw / 2).coerceIn(0.0, max(0.0, iw - sw))
    val sy = (crop.focusY * ih - sh / 2).coerceIn(0.0, max(0.0, ih - sh))

    return Box(
        x = sx,
        y = sy,
        width = sw,
        height = sh
    )
}

/** The largest box of aspect [aspect] inside [box], placed by [align] horizontally and centered vertically. */
internal fun contained(aspect: Double, box: Box, align: HAlign): Box {
    val w = min(box.width, box.height * aspect)
    val h = w / aspect
    val x = when (align) {
        HAlign.LEFT -> box.x
        HAlign.CENTER -> box.x + (box.width - w) / 2
        HAlign.RIGHT -> box.x + box.width - w
    }

    return Box(
        x = x,
        y = box.y + (box.height - h) / 2,
        width = w,
        height = h
    )
}

internal fun planLogo(layer: Layer.Logo, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val tokens = renderContext.tokens
    val variantRef = tokens.logos[layer.variant] ?: tokens.logos[LogoVariant.PRIMARY]
    val ref = layer.asset ?: variantRef
    val image = ref?.let { renderContext.images.image(it) }
    val aspect = when {
        image != null -> image.width.toDouble() / image.height
        layer.asset == null -> tokens.logoAspects[layer.variant] ?: tokens.logoAspects[LogoVariant.PRIMARY]
        else -> null
    }

    // What is drawn is the logo's own rectangle inside the box; a missing logo draws the hatch over the whole box.
    val drawn = if (aspect != null) contained(aspect, box, layer.align) else box
    val metrics = metricsFor(layer = layer, bounds = drawn, shadow = null)

    return LayerPlan(metrics = metrics, shadow = null) { g, scale ->
        if (image == null) {
            drawHatch(g, box)
        } else {
            drawPicture(
                g = g,
                image = image,
                sx = 0.0,
                sy = 0.0,
                sw = image.width.toDouble(),
                sh = image.height.toDouble(),
                dest = drawn,
                scale = scale
            )
        }
    }
}
