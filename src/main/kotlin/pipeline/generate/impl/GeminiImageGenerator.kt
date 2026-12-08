package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.time.Duration

/** The Gemini image model used unless the owner names another. */
const val DEFAULT_GEMINI_IMAGE_MODEL = "gemini-nano-banana-2.1"

/**
 * Generates images with Google's Gemini Interactions API. The HTTP call is the function [send], so tests give it
 * scripted replies and never touch the network; [geminiImageGenerator] builds the one wired to the real service.
 */
class GeminiImageGenerator(
    override val model: String = DEFAULT_GEMINI_IMAGE_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val send: Send
) : ImageGenerator {
    override val id = "gemini"
    override val usesReference = true

    /**
     * Asks Gemini for an image, sending the [reference] photo with the prompt when there is one, retrying transient
     * failures, and throws [ImageGenerationException] if none arrives.
     */
    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val body = geminiImageRequestBody(model, prompt, ratio, reference)
        return requestImage(GEMINI, retryWait, ::geminiImageData) { send(body) }
    }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in a request header. */
fun geminiImageGenerator(apiKey: String, model: String): GeminiImageGenerator =
    GeminiImageGenerator(model, send = geminiSend(apiKey, GEMINI_URL, maxBytes = null))

/**
 * Builds the request JSON. It takes the ratio's label as the aspect ratio, and "2K" is at least every output size.
 * Without a [reference] the input is the prompt text; with one it is the prompt and then the photo, as the Interactions
 * API takes them.
 */
internal fun geminiImageRequestBody(
    model: String,
    prompt: String,
    ratio: AspectRatio,
    reference: ReferenceImage? = null
): String =
    GeminiRequest(
        model = model,
        input = geminiInput(prompt, listOfNotNull(reference?.let { imageBlock(it.bytes, it.mimeType) })),
        responseFormat = ResponseFormat(
            type = "image",
            mimeType = "image/jpeg",
            aspectRatio = ratio.label,
            imageSize = "2K"
        )
    ).toJson()

/** Finds the Base64 text of the first image in a successful reply, or explains why the reply has none. */
private fun geminiImageData(body: String): String {
    val output = replyJson.decodeFromString<GeminiReply>(body).output
    return output.firstOrNull { it.type == "image" }?.data ?: throw ImageGenerationException(noImageMessage(output))
}

private fun noImageMessage(blocks: List<GeminiContent>): String {
    val text = blocks.filter { it.type == "text" }.mapNotNull { it.text }.joinToString(" ")
    if (text.isEmpty()) return "Gemini returned no image"
    return "Gemini returned no image, only text: ${text.take(MAX_QUOTED_CHARACTERS)}"
}
