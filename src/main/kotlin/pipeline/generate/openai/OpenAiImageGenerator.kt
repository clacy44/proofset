package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.models.images.ImageGenerateParams
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.MAX_IMAGE_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.REQUEST_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.decodeImageData
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The OpenAI image model used unless the owner names another. */
const val DEFAULT_OPENAI_IMAGE_MODEL = "gpt-image-2.5-sunburst"

/**
 * Generates images with OpenAI's image generations API through the SDK [client] ([openAiImageGenerator] builds the real
 * one; a test builds one on a server of its own).
 */
class OpenAiImageGenerator internal constructor(
    override val model: String = DEFAULT_OPENAI_IMAGE_MODEL,
    private val client: OpenAiClient
) : ImageGenerator {
    override val id = "openai"

    /**
     * Asks OpenAI for an image, retrying transient failures, and throws [ImageGenerationException] if none arrives. The
     * whole call, retries included, may take [REQUEST_TIMEOUT], and a reply of more than [MAX_IMAGE_REPLY_BYTES] is
     * refused.
     */
    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val data = client.imageData(openAiRequest(model, prompt, ratio))
            ?: throw ImageGenerationException("OpenAI returned no image")
        // Decoding a few megabytes is work for the CPU, not for the thread that waited for the reply.
        return withContext(Dispatchers.Default) { decodeImageData(OPENAI, data) }
    }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in the Authorization header. */
fun openAiImageGenerator(apiKey: String, model: String, baseUrl: String = OPENAI_BASE): OpenAiImageGenerator =
    OpenAiImageGenerator(model, openAiClient(apiKey, baseUrl, maxReplyBytes = MAX_IMAGE_REPLY_BYTES))

/** Builds the request: only the model, prompt, size and output format are sent; the models reject response_format. */
internal fun openAiRequest(model: String, prompt: String, ratio: AspectRatio): ImageGenerateParams =
    ImageGenerateParams.builder()
        .model(model)
        .prompt(prompt)
        .size(openAiSize(ratio))
        .outputFormat(ImageGenerateParams.OutputFormat.JPEG)
        .build()

/**
 * The size to request for [ratio], as "WIDTHxHEIGHT". It is chosen so that both sides are multiples of 16, which
 * the models require, and the shape is exactly the ratio, so no crop is needed to fix it.
 */
internal fun openAiSize(ratio: AspectRatio): String =
    when (ratio) {
        AspectRatio.SQUARE -> "2048x2048"
        AspectRatio.PORTRAIT -> "1152x2048"
        AspectRatio.LANDSCAPE -> "2048x1152"
    }
