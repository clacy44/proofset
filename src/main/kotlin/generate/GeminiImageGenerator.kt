package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The Gemini image model used unless the owner names another. */
const val DEFAULT_GEMINI_IMAGE_MODEL = "gemini-nano-banana-2.1"

private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
private const val GEMINI_API_REVISION = "2026-05-20"
private const val MAX_QUOTED_CHARACTERS = 300
private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class GeminiReply(val steps: List<GeminiStep> = emptyList())

@Serializable
private data class GeminiStep(val type: String = "", val content: List<GeminiContent> = emptyList())

@Serializable
private data class GeminiContent(val type: String = "", val data: String? = null, val text: String? = null)

@Serializable
private data class GeminiErrorReply(val error: GeminiError? = null)

@Serializable
private data class GeminiError(val message: String? = null)

/**
 * Generates images with Google's Gemini Interactions API. The HTTP call is the function [send], so tests give it
 * scripted replies and never touch the network; [geminiImageGenerator] builds the one wired to the real service.
 */
class GeminiImageGenerator(
    private val model: String = DEFAULT_GEMINI_IMAGE_MODEL,
    private val retryWait: Duration = 2.seconds,
    private val send: suspend (body: String) -> HttpReply,
) : ImageGenerator {
    override val id = "gemini"

    /** Asks Gemini for an image, retrying transient failures, and throws [ImageGenerationException] if none arrives. */
    override suspend fun generate(prompt: String, ratio: AspectRatio): ByteArray {
        val reply = sendWithRetries(retryWait) { send(geminiRequestBody(model, prompt, ratio)) }
        if (reply.status != 200) throw ImageGenerationException(failureMessage(reply))
        return imageFromGeminiReply(reply.body)
    }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in a request header. */
fun geminiImageGenerator(apiKey: String, model: String = DEFAULT_GEMINI_IMAGE_MODEL): GeminiImageGenerator {
    val headers = mapOf("x-goog-api-key" to apiKey, "Api-Revision" to GEMINI_API_REVISION)
    return GeminiImageGenerator(model) { body -> postJson(GEMINI_URL, headers, body) }
}

/** Builds the request JSON. A 2K image means every later crop is a downscale, never an upscale. */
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

/** Finds the first image in a successful reply and decodes it, or explains why the reply has none. */
internal fun imageFromGeminiReply(body: String): ByteArray {
    val reply = try {
        json.decodeFromString<GeminiReply>(body)
    } catch (e: SerializationException) {
        throw ImageGenerationException("Gemini sent a reply that could not be read: ${e.message}")
    }
    val blocks = reply.steps.filter { it.type == "model_output" }.flatMap { it.content }
    val data = blocks.firstOrNull { it.type == "image" }?.data
        ?: throw ImageGenerationException(noImageMessage(blocks))
    return try {
        Base64.getDecoder().decode(data)
    } catch (e: IllegalArgumentException) {
        throw ImageGenerationException("Gemini sent image data that is not valid Base64")
    }
}

private fun noImageMessage(blocks: List<GeminiContent>): String {
    val text = blocks.filter { it.type == "text" }.mapNotNull { it.text }.joinToString(" ")
    return if (text.isEmpty()) "Gemini returned no image" else "Gemini returned no image, only text: ${text.take(MAX_QUOTED_CHARACTERS)}"
}

private fun failureMessage(reply: HttpReply): String {
    val problem = if (reply.status == 0) "Gemini did not reply" else "Gemini returned HTTP ${reply.status}"
    val detail = serviceMessage(reply.body) ?: reply.body.take(MAX_QUOTED_CHARACTERS)
    return if (detail.isBlank()) problem else "$problem: $detail"
}

private fun serviceMessage(body: String): String? =
    try {
        json.decodeFromString<GeminiErrorReply>(body).error?.message
    } catch (e: SerializationException) {
        null
    }
