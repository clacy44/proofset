package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio
import kotlin.time.Duration
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The Gemini image model used unless the owner names another. */
const val DEFAULT_GEMINI_IMAGE_MODEL = "gemini-nano-banana-2.1"

private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
private const val GEMINI_API_REVISION = "2026-05-20"

@Serializable
private data class GeminiReply(val steps: List<GeminiStep> = emptyList())

@Serializable
private data class GeminiStep(val type: String = "", val content: List<GeminiContent> = emptyList())

@Serializable
private data class GeminiContent(val type: String = "", val data: String? = null, val text: String? = null)

/**
 * Generates images with Google's Gemini Interactions API. The HTTP call is the function [send], so tests give it
 * scripted replies and never touch the network; [geminiImageGenerator] builds the one wired to the real service.
 */
class GeminiImageGenerator(
    private val model: String = DEFAULT_GEMINI_IMAGE_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val send: suspend (body: String) -> HttpReply,
) : ImageGenerator {
    override val id = "gemini"

    /** Asks Gemini for an image, retrying transient failures, and throws [ImageGenerationException] if none arrives. */
    override suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray =
        requestImage("Gemini", retryWait, ::geminiImageData) { send(geminiRequestBody(model, prompt, ratio)) }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in a request header. */
fun geminiImageGenerator(apiKey: String, model: String): GeminiImageGenerator {
    val headers = mapOf("x-goog-api-key" to apiKey, "Api-Revision" to GEMINI_API_REVISION)
    return GeminiImageGenerator(model) { body -> postJson(GEMINI_URL, headers, body) }
}

/** Builds the request JSON. It takes the ratio's label as the aspect ratio, and "2K" is at least every output size. */
internal fun geminiRequestBody(model: String, prompt: String, ratio: AspectRatio): String =
    buildJsonObject {
        put("model", model)
        put("input", prompt)
        put("response_format", buildJsonObject {
            put("type", "image")
            put("mime_type", "image/jpeg")
            put("aspect_ratio", ratio.label)
            put("image_size", "2K")
        })
    }.toString()

/** Finds the Base64 text of the first image in a successful reply, or explains why the reply has none. */
private fun geminiImageData(body: String): String {
    val reply = replyJson.decodeFromString<GeminiReply>(body)
    val blocks = reply.steps.filter { it.type == "model_output" }.flatMap { it.content }
    return blocks.firstOrNull { it.type == "image" }?.data ?: throw ImageGenerationException(noImageMessage(blocks))
}

private fun noImageMessage(blocks: List<GeminiContent>): String {
    val text = blocks.filter { it.type == "text" }.mapNotNull { it.text }.joinToString(" ")
    if (text.isEmpty()) return "Gemini returned no image"
    return "Gemini returned no image, only text: ${text.take(MAX_QUOTED_CHARACTERS)}"
}
