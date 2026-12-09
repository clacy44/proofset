package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.gaos.models.interactions.Content
import com.google.genai.gaos.models.interactions.CreateModelInteraction
import com.google.genai.gaos.models.interactions.CreateModelInteractionResponseFormat
import com.google.genai.gaos.models.interactions.ImageContent
import com.google.genai.gaos.models.interactions.ImageResponseFormat
import com.google.genai.gaos.models.interactions.ImageResponseFormatAspectRatio
import com.google.genai.gaos.models.interactions.ImageResponseFormatImageSize
import com.google.genai.gaos.models.interactions.ImageResponseFormatMimeType
import com.google.genai.gaos.models.interactions.ResponseFormat
import com.google.genai.gaos.models.interactions.TextContent
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.MAX_IMAGE_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import io.github.clacy44.creative.pipeline.generate.REQUEST_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.decodeImageData
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Gemini image model used unless the owner names another. */
const val DEFAULT_GEMINI_IMAGE_MODEL = "gemini-nano-banana-2.1"

/**
 * Generates images with Google's Gemini Interactions API through the SDK [client] ([geminiImageGenerator] builds the
 * real one; a test builds one on a server of its own).
 */
class GeminiImageGenerator internal constructor(
    override val model: String = DEFAULT_GEMINI_IMAGE_MODEL,
    private val client: GeminiClient
) : ImageGenerator {

    override val id = "gemini"
    override val usesReference = true

    /**
     * Asks Gemini for an image, sending the [reference] photo with the prompt when there is one, retrying transient
     * failures (the client does, as [imageRetry] says), and throws [ImageGenerationException] if none arrives. The
     * whole call, retries included, may take [REQUEST_TIMEOUT], and a reply of more than [MAX_IMAGE_REPLY_BYTES] is
     * refused.
     */
    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val output = client.interaction(geminiImageRequest(model, prompt, ratio, reference)).output
        val data = output.asSequence().filterIsInstance<ImageContent>().firstOrNull()?.data()?.getOrNull()
            ?: throw ImageGenerationException(noImageMessage(output))
        // Decoding a few megabytes is work for the CPU, not for the thread that waited for the reply.
        return withContext(Dispatchers.Default) { decodeImageData(GEMINI, data) }
    }
}

/** Builds the generator for the real service; the [apiKey] only ever travels in a request header. */
fun geminiImageGenerator(apiKey: String, model: String, baseUrl: String = GEMINI_BASE): GeminiImageGenerator =
    GeminiImageGenerator(model, geminiClient(apiKey, baseUrl, imageRetry(), MAX_IMAGE_REPLY_BYTES))

/**
 * Builds the request. It takes the ratio's label as the aspect ratio, and "2K" is at least every output size. Without a
 * [reference] the input is the prompt text; with one it is the prompt and then the photo, as the Interactions API takes
 * them.
 */
internal fun geminiImageRequest(
    model: String,
    prompt: String,
    ratio: AspectRatio,
    reference: ReferenceImage? = null
): CreateModelInteraction {
    val format = ImageResponseFormat.builder()
        .mimeType(ImageResponseFormatMimeType.IMAGE_JPEG)
        .aspectRatio(ImageResponseFormatAspectRatio.of(ratio.label))
        .imageSize(ImageResponseFormatImageSize.TWO_K)
        .build()

    return CreateModelInteraction.builder()
        .model(model)
        .input(GeminiRequest.input(prompt, listOfNotNull(reference?.let(::imageBlockOf))))
        .responseFormat(CreateModelInteractionResponseFormat.of(ResponseFormat.of(format)))
        .build()
}

private fun imageBlockOf(reference: ReferenceImage) = GeminiRequest.imageBlock(reference.bytes, reference.mimeType)

private fun noImageMessage(blocks: List<Content>): String {
    val text = blocks.asSequence()
        .filterIsInstance<TextContent>()
        .mapNotNull { it.text().getOrNull() }
        .joinToString(" ")

    if (text.isEmpty())
        return "Gemini returned no image"

    return "Gemini returned no image, only text: ${text.take(MAX_QUOTED_CHARACTERS)}"
}
