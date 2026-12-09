package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.gaos.models.interactions.CreateModelInteraction
import com.google.genai.gaos.models.interactions.CreateModelInteractionResponseFormat
import com.google.genai.gaos.models.interactions.GenerationConfig
import com.google.genai.gaos.models.interactions.ImageContent
import com.google.genai.gaos.models.interactions.ImageContentMimeType
import com.google.genai.gaos.models.interactions.InteractionsInput
import com.google.genai.gaos.models.interactions.ResponseFormat
import com.google.genai.gaos.models.interactions.TextContent
import com.google.genai.gaos.models.interactions.TextResponseFormat
import com.google.genai.gaos.models.interactions.TextResponseFormatMimeType
import com.google.genai.gaos.models.interactions.ThinkingLevel
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The parts every Gemini request is made of; the request of each caller is built in its own file. */
internal object GeminiRequest {
    /** A picture of a request's input: the [bytes] as Base64 under their [mimeType]. */
    fun imageBlock(bytes: ByteArray, mimeType: String): ImageContent =
        ImageContent.builder()
            .data(Base64.getEncoder().encodeToString(bytes))
            .mimeType(ImageContentMimeType.of(mimeType))
            .build()

    /** The input: [text] alone as a string, or the text block followed by [images] in order. */
    fun input(text: String, images: List<ImageContent>): InteractionsInput =
        if (images.isEmpty()) {
            InteractionsInput.of(text)
        } else {
            InteractionsInput.ofContent(buildList { add(TextContent.builder().text(text).build()); addAll(images) })
        }

    /**
     * A text request answered as JSON and kept nowhere on the provider's side (store is false; a repair carries the
     * earlier answer in its prompt). [maxOutputTokens] is the answer's budget, the model's thinking counted. The
     * [schema] is sent when there is one, and the [pictures] follow the prompt, one image block each.
     */
    fun text(
        model: String,
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String,
        maxOutputTokens: Int,
        schema: JsonObject? = null
    ): CreateModelInteraction {
        val format = TextResponseFormat.builder()
            .mimeType(TextResponseFormatMimeType.APPLICATION_JSON)
            .schema(schema?.mapValues { it.value.toPlain() })
            .build()

        return CreateModelInteraction.builder()
            .model(model)
            .systemInstruction(system)
            .input(input(prompt, pictures.map { imageBlock(it.bytes, it.mimeType) }))
            .store(false)
            .generationConfig(
                GenerationConfig.builder()
                    .thinkingLevel(ThinkingLevel.of(thinking))
                    .maxOutputTokens(maxOutputTokens)
                    .build()
            )
            .responseFormat(CreateModelInteractionResponseFormat.of(ResponseFormat.of(format)))
            .build()
    }

    /** [this] as the plain values (maps, lists, strings, numbers, booleans) the SDK writes as JSON. */
    private fun JsonElement.toPlain(): Any? = when (this) {
        is JsonObject -> mapValues { it.value.toPlain() }
        is JsonArray -> map { it.toPlain() }
        is JsonNull -> null
        is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull
    }
}
