package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.pipeline.template.heroShapesNeeded
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private val suppliedNames = listOf("hero.png", "hero.jpg", "hero.jpeg")
private val referenceNames = listOf("reference.png", "reference.jpg", "reference.jpeg")
private val pngSignature = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

/** How a hero is obtained for each output ratio: one square image cropped to every ratio, or one image per ratio. */
enum class HeroMode { SINGLE, PER_RATIO }

/**
 * The shape to generate for an output ratio when every ratio is generated as such: the square in single mode, the ratio
 * itself in per-ratio mode. The pipeline's per-ratio runs instead generate the shapes the template and formats use
 * ([heroShapesNeeded]), and pass them to resolveHeroes.
 */
fun generationShape(output: AspectRatio, mode: HeroMode): AspectRatio = when (mode) {
    HeroMode.SINGLE -> AspectRatio.SQUARE
    HeroMode.PER_RATIO -> output
}

/** Where a hero image came from, which the report shows because generation is what costs money. */
@Serializable
enum class HeroSource {
    @SerialName("supplied") SUPPLIED,
    @SerialName("generatedEarlier") GENERATED_EARLIER,
    @SerialName("generatedNow") GENERATED_NOW,
    @SerialName("placeholder") PLACEHOLDER
}

/**
 * A hero image and where it came from. [fromReference] is true for a generated image that was made from the product's
 * reference photo. [key] is the storage key the image was read from or written to, such as
 * "citrus-sparkling-water/hero.png", and null for a placeholder, which is never saved. A plain class, because a
 * BufferedImage has no value equality to give a data class.
 */
class Hero(
    val image: BufferedImage,
    val source: HeroSource,
    val fromReference: Boolean = false,
    val key: String? = null
)

/**
 * The brand's [logo] as a reference image for a generator, encoded as PNG so that any transparency is kept; null when
 * it cannot be encoded. Handed to [resolveHeroes] for a product that has no photograph of its own.
 */
fun logoReference(logo: BufferedImage): ReferenceImage? {
    val png = ByteArrayOutputStream()
    return if (ImageIO.write(logo, "png", png)) ReferenceImage(png.toByteArray(), "image/png") else null
}

/**
 * The product's reference photo from [assets], the first of reference.png, .jpg and .jpeg that exists, or null when it
 * has none.
 */
private fun findReference(product: Product, assets: Storage): ReferenceImage? {
    val key = referenceKeys(product).firstOrNull(assets::exists) ?: return null
    val mimeType = if (key.endsWith(".png")) "image/png" else "image/jpeg"

    return ReferenceImage(assets.read(key), mimeType)
}

/**
 * True when [product] has a reference photo in [assets]. It only asks the storage whether one exists and reads nothing.
 */
fun hasReference(product: Product, assets: Storage): Boolean = referenceKeys(product).any(assets::exists)

private fun referenceKeys(product: Product) = referenceNames.map { "${product.id}/$it" }

/**
 * Finds or makes the hero image for [product] in one generation [shape]: a supplied asset wins, then an image generated
 * on an earlier run for the same shape and [prompt], and only then a call to [generator]. [withReference] means the
 * prompt was written for the product's reference photo. The photo is then read from [assets] and handed to the
 * generator, but only after the supplied-hero check, so a supplied hero never reads it. A generated image is saved to
 * [assets] unless the generator is a placeholder. Its name hashes the prompt and then the photo's bytes, so with no
 * reference it is the name earlier runs used, and a different photo gives a different name and so generates again. An
 * image generated with a reference photo, now or earlier, has [Hero.fromReference] set. [logo] is the brand's logo,
 * attached as the reference when no photo is attached; the prompt was then written for the logo. Such an image names
 * itself by the prompt and the logo's bytes, and has [Hero.fromReference] clear, since no photograph of the product was
 * used.
 */
suspend fun resolveHero(
    product: Product,
    shape: AspectRatio,
    prompt: String,
    assets: Storage,
    generator: ImageGenerator,
    withReference: Boolean = false,
    logo: ReferenceImage? = null
): Hero {
    val supplied = suppliedNames
        .map { "${product.id}/$it" }
        .firstOrNull(assets::exists)

    if (supplied != null)
        return Hero(decode(assets.read(supplied), supplied), HeroSource.SUPPLIED, key = supplied)

    val photo = if (withReference) findReference(product, assets) else null
    val fromReference = photo != null
    val reference = photo ?: logo
    val earlier = listOf("png", "jpg")
        .map { extension -> generatedKey(product, shape, prompt, reference, extension) }
        .firstOrNull(assets::exists)

    if (earlier != null)
        return Hero(
            image = decode(assets.read(earlier), earlier),
            source = HeroSource.GENERATED_EARLIER,
            fromReference = fromReference,
            key = earlier
        )

    val bytes = generator.generate(prompt, shape, reference)
    val image = decode(bytes, "the image from generator ${generator.id}")

    if (generator.isPlaceholder)
        return Hero(image, HeroSource.PLACEHOLDER)

    val extension = if (isPng(bytes)) "png" else "jpg"
    val key = generatedKey(product, shape, prompt, reference, extension)
    assets.write(key, bytes)

    return Hero(
        image = image,
        source = HeroSource.GENERATED_NOW,
        fromReference = fromReference,
        key = key
    )
}

private fun generatedKey(
    product: Product,
    shape: AspectRatio,
    prompt: String,
    reference: ReferenceImage?,
    extension: String
) = "${product.id}/generated-${shape.folder}-${inputHash(prompt, reference)}.$extension"

private fun inputHash(prompt: String, reference: ReferenceImage?): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(prompt.toByteArray(Charsets.UTF_8))

    if (reference != null)
        digest.update(reference.bytes)

    return HexFormat
        .of()
        .formatHex(digest.digest())
        .take(8)
}

private fun isPng(bytes: ByteArray) = bytes.take(pngSignature.size) == pngSignature.toList()

private fun decode(bytes: ByteArray, origin: String): BufferedImage {
    val message = "$origin is not a readable image"

    val image = try {
        ImageIO.read(ByteArrayInputStream(bytes))
    } catch (e: IOException) {
        throw IllegalStateException(message, e)
    }

    return image ?: error(message)
}
