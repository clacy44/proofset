package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.time.Duration
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The OpenAI image model used unless the owner names another. */
const val DEFAULT_OPENAI_IMAGE_MODEL = "gpt-image-2.5-sunburst"

private const val OPENAI_URL = "https://api.openai.com/v1/images/generations"

@Serializable
private data class OpenAiReply(val data: List<OpenAiImage> = emptyList())

@Serializable
private data class OpenAiImage(@SerialName("b64_json") val b64Json: String? = null)

/**
 * Generates images with OpenAI's image generations API. The HTTP call is the function [send], so tests give it
 * scripted replies and never touch the network; [openAiImageGenerator] builds the one wired to the real service.
 */
class OpenAiImageGenerator(
    override val model: String = DEFAULT_OPENAI_IMAGE_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val send: Send
) : ImageGenerator {
    override val id = "openai"

    /** Asks OpenAI for an image, retrying transient failures, and throws [ImageGenerationException] if none arrives. */
    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray =
        requestImage("OpenAI", retryWait, ::openAiImageData) { send(openAiRequestBody(model, prompt, ratio)) }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in the Authorization header. */
fun openAiImageGenerator(apiKey: String, model: String): OpenAiImageGenerator {
    val headers = mapOf("Authorization" to "Bearer $apiKey")
    return OpenAiImageGenerator(model) { body -> postJson(OPENAI_URL, headers, body, "OpenAI") }
}

/**
 * The request: only these four fields are sent; the models reject response_format. [outputFormat] has no default,
 * because a default would not be written.
 */
@Serializable
private data class OpenAiRequest(
    val model: String,
    val prompt: String,
    val size: String,
    @SerialName("output_format") val outputFormat: String
)

/** Builds the request JSON. */
internal fun openAiRequestBody(model: String, prompt: String, ratio: AspectRatio): String =
    Json.encodeToString(OpenAiRequest(model, prompt, openAiSize(ratio), outputFormat = "jpeg"))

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

/**
 * Finds the Base64 text of the first image in a successful reply, or throws [ImageGenerationException] when it has
 * none.
 */
private fun openAiImageData(body: String): String =
    replyJson.decodeFromString<OpenAiReply>(body).data.firstOrNull()?.b64Json
        ?: throw ImageGenerationException("OpenAI returned no image")
