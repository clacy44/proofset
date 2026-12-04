package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio
import kotlin.time.Duration
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
    private val model: String = DEFAULT_OPENAI_IMAGE_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val send: suspend (body: String) -> HttpReply,
) : ImageGenerator {
    override val id = "openai"

    /** Asks OpenAI for an image, retrying transient failures, and throws [ImageGenerationException] if none arrives. */
    override suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray =
        requestImage("OpenAI", retryWait, ::openAiImageData) { send(openAiRequestBody(model, prompt, ratio)) }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in the Authorization header. */
fun openAiImageGenerator(apiKey: String, model: String): OpenAiImageGenerator {
    val headers = mapOf("Authorization" to "Bearer $apiKey")
    return OpenAiImageGenerator(model) { body -> postJson(OPENAI_URL, headers, body) }
}

/** Builds the request JSON. Only these four fields are sent; the models reject response_format. */
internal fun openAiRequestBody(model: String, prompt: String, ratio: AspectRatio): String =
    buildJsonObject {
        put("model", model)
        put("prompt", prompt)
        put("size", openAiSize(ratio))
        put("output_format", "jpeg")
    }.toString()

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

/** Finds the Base64 text of the first image in a successful reply, or throws [ImageGenerationException] when it has none. */
private fun openAiImageData(body: String): String =
    replyJson.decodeFromString<OpenAiReply>(body).data.firstOrNull()?.b64Json
        ?: throw ImageGenerationException("OpenAI returned no image")
