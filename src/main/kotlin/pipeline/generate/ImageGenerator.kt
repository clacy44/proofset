package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.model.AspectRatio

/**
 * Raised when a provider cannot produce an image, or a layout plan (a [LayoutWriter] throws it too). Its message is
 * what the report shows for that product, so it says what the provider said and never contains the API key. The message
 * can hold the provider's own words, uncleaned (its error text, or the start of a reply that had none): it is never
 * shown or logged as it is, and only providerFailureMessage (studio/picture/RecordingGenerator.kt) turns it into what a
 * person reads, with links, secrets and length taken out.
 */
open class ImageGenerationException(message: String) : Exception(message)

/**
 * A photo of the real product, given to a generator so that the picture it makes shows that product. [mimeType] is
 * "image/png" or "image/jpeg". A plain class, because a byte array has no value equality to give a data class.
 */
class ReferenceImage(
    val bytes: ByteArray,
    val mimeType: String
)

/** The seam between the pipeline and any image provider, so a provider is one new file and tests need no network. */
interface ImageGenerator {
    /** Names the generator in the report, for example "gemini" or "placeholder". */
    val id: String

    /**
     * The provider's model name, which the studio records with each image it makes; null when the generator has none.
     */
    val model: String? get() = null

    /** True only for stand-in output, which must never be saved to the asset library. */
    val isPlaceholder: Boolean get() = false

    /** True when [generate] builds its picture around a reference photo, so the caller should find one and pass it. */
    val usesReference: Boolean get() = false

    /**
     * Returns an encoded image (PNG or JPEG) in roughly the shape of [ratio] and at least the ratio's output size,
     * so every later crop is a downscale. A provider that cannot produce the exact ratio returns its nearest shape,
     * and the composer crops to the exact size.
     *
     * Callers pass a [reference] only to a generator whose [usesReference] is true; the others are never given one.
     */
    suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage? = null): ByteArray
}
