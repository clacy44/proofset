package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio

/**
 * Raised when a provider cannot produce an image. Its message is what the report shows for that product, so it
 * says what the provider said and never contains the API key.
 */
class ImageGenerationException(message: String) : Exception(message)

/** The seam between the pipeline and any image provider, so a provider is one new file and tests need no network. */
interface ImageGenerator {
    /** Names the generator in the report, for example "gemini" or "placeholder". */
    val id: String

    /** True only for stand-in output, which must never be saved to the asset library. */
    val isPlaceholder: Boolean get() = false

    /**
     * Returns an encoded image (PNG or JPEG) in roughly the shape of [ratio] and at least the ratio's output size,
     * so every later crop is a downscale. A provider that cannot produce the exact ratio returns its nearest shape,
     * and the composer crops to the exact size.
     */
    suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray
}
