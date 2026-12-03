package io.github.clacy44.creative.hero

import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Product
import io.github.clacy44.creative.storage.Storage
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO

private val suppliedNames = listOf("hero.png", "hero.jpg", "hero.jpeg")
private val pngSignature = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

/** How a hero is obtained for each output ratio: one square image cropped to every ratio, or one image per ratio. */
enum class HeroMode { SINGLE, PER_RATIO }

/** The shape to generate for an output ratio. This one function is the whole difference between the two hero modes. */
fun generationShape(output: AspectRatio, mode: HeroMode): AspectRatio = when (mode) {
    HeroMode.SINGLE -> AspectRatio.SQUARE
    HeroMode.PER_RATIO -> output
}

/** Where a hero image came from, which the report shows because generation is what costs money. */
enum class HeroSource { SUPPLIED, GENERATED_EARLIER, GENERATED_NOW, PLACEHOLDER }

/** A hero image and where it came from. A plain class, because a BufferedImage has no value equality to give a data class. */
class Hero(val image: BufferedImage, val source: HeroSource)

/**
 * Finds or makes the hero image for [product] in one generation [shape]: a supplied asset wins, then an image
 * generated on an earlier run for the same shape and [prompt], and only then a call to [generator].
 * A generated image is saved to [assets] unless the generator is a placeholder.
 */
suspend fun resolveHero(
    product: Product,
    shape: AspectRatio,
    prompt: String,
    assets: Storage,
    generator: ImageGenerator,
): Hero {
    val supplied = suppliedNames.map { "${product.id}/$it" }.firstOrNull(assets::exists)
    if (supplied != null) return Hero(decode(assets.read(supplied), product, supplied), HeroSource.SUPPLIED)
    val earlier = listOf("png", "jpg").map { generatedKey(product, shape, prompt, it) }.firstOrNull(assets::exists)
    if (earlier != null) return Hero(decode(assets.read(earlier), product, earlier), HeroSource.GENERATED_EARLIER)

    val bytes = generator.generate(prompt, shape)
    val image = decode(bytes, product, "the image from generator ${generator.id}")
    if (generator.isPlaceholder) return Hero(image, HeroSource.PLACEHOLDER)
    assets.write(generatedKey(product, shape, prompt, if (isPng(bytes)) "png" else "jpg"), bytes)
    return Hero(image, HeroSource.GENERATED_NOW)
}

private fun generatedKey(product: Product, shape: AspectRatio, prompt: String, extension: String) =
    "${product.id}/generated-${shape.folder}-${promptHash(prompt)}.$extension"

private fun promptHash(prompt: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(prompt.toByteArray(Charsets.UTF_8))
    return HexFormat.of().formatHex(digest).take(8)
}

private fun isPng(bytes: ByteArray) = bytes.take(pngSignature.size) == pngSignature.toList()

private fun decode(bytes: ByteArray, product: Product, origin: String): BufferedImage {
    val message = "product ${product.id}: $origin is not a readable image"
    val image = try {
        ImageIO.read(ByteArrayInputStream(bytes))
    } catch (e: IOException) {
        throw IllegalStateException(message, e)
    }
    return image ?: error(message)
}
