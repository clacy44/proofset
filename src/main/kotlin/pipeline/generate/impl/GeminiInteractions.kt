package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.PromptPicture
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

// The Gemini Interactions API, as read on 2026-12-05 and 2026-12-06 (the pages are the authority, not these notes):
//   the request (input, response_format, generation_config):   https://aistudio.google.com/api-reference/interactions-api/create-interaction.md
//   JSON output with a schema:                                   https://aistudio.google.com/docs/structured-output.md.txt
//   the reply (model_output steps of content blocks):            https://aistudio.google.com/docs/interactions-breaking-changes-may-2026
//   thinking_level, max_output_tokens and the usage counts:      https://aistudio.google.com/docs/thinking.md
//   model ids:                                                   https://aistudio.google.com/docs/models.md.txt

/** The one endpoint of all four Gemini callers; the model is named in the request body. */
internal const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"

/** The revision of the API's reply format that the callers read; sent as a header. */
internal const val GEMINI_API_REVISION = "2026-05-20"

/** The provider as every sentence of a Gemini call names it. */
internal const val GEMINI = "Gemini"

/** The largest reply of a text call (layout, locate, look) that is read, in bytes. */
const val MAX_LAYOUT_REPLY_BYTES = 512 * 1024

/** The headers every call carries; the [apiKey] only ever travels here. */
internal fun geminiHeaders(apiKey: String): Map<String, String> = mapOf(
    "x-goog-api-key" to apiKey,
    "Api-Revision" to GEMINI_API_REVISION
)

/**
 * The real transport: one POST to [url]. With [maxBytes] the reply is read through a stream and refused past it;
 * without it the whole reply is read.
 */
internal fun geminiSend(apiKey: String, url: String, maxBytes: Long?): Send {
    val headers = geminiHeaders(apiKey)
    return { body -> postJson(url, headers, body, GEMINI, maxBytes) }
}

/**
 * The transport of the three text callers: a reply is refused past [MAX_LAYOUT_REPLY_BYTES], so none is held in memory
 * whole before it is measured.
 */
internal fun geminiTextSend(apiKey: String, url: String): Send = geminiSend(
    apiKey,
    url,
    MAX_LAYOUT_REPLY_BYTES.toLong()
)

/**
 * One request. The properties are in the order the bytes have always had, and a property left null is not written (the
 * default Json does not write a value equal to its default), so no property of this class or of the classes below may
 * have a default other than null.
 */
@Serializable
internal data class GeminiRequest(
    val model: String,
    @SerialName("system_instruction") val systemInstruction: String? = null,
    val input: JsonElement,
    val store: Boolean? = null,
    @SerialName("generation_config") val generationConfig: GenerationConfig? = null,
    @SerialName("response_format") val responseFormat: ResponseFormat
) {
    fun toJson(): String = Json.encodeToString(this)
}

@Serializable
internal data class GenerationConfig(
    @SerialName("thinking_level") val thinkingLevel: String,
    @SerialName("max_output_tokens") val maxOutputTokens: Int
)

@Serializable
internal data class ResponseFormat(
    val type: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("aspect_ratio") val aspectRatio: String? = null,
    @SerialName("image_size") val imageSize: String? = null,
    val schema: JsonObject? = null
)

/** A block of a request's input: text, or an image as Base64 [data]. The reply's block is [GeminiContent]. */
@Serializable
internal data class GeminiInputBlock(
    val type: String,
    val text: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    val data: String? = null
)

internal fun imageBlock(bytes: ByteArray, mimeType: String) =
    GeminiInputBlock(type = "image", mimeType = mimeType, data = Base64.getEncoder().encodeToString(bytes))

/** The input: [text] alone as a string, or the text block followed by [images] in order. */
internal fun geminiInput(text: String, images: List<GeminiInputBlock>): JsonElement =
    if (images.isEmpty()) JsonPrimitive(text) else Json.encodeToJsonElement(listOf(GeminiInputBlock(type = "text", text = text)) + images)

/**
 * A text request answered as JSON and kept nowhere on the provider's side ("store" is false; a repair carries the
 * earlier answer in its prompt): the layout writer's, the locator's and the looker's. [maxOutputTokens] is the answer's
 * budget, the model's thinking counted. The [schema] is sent when there is one. The pictures follow the prompt, one
 * image block each, in order.
 */
internal fun geminiTextRequest(
    model: String,
    system: String,
    prompt: String,
    pictures: List<PromptPicture>,
    thinking: String,
    maxOutputTokens: Int,
    schema: JsonObject? = null
) = GeminiRequest(
    model = model,
    systemInstruction = system,
    input = geminiInput(prompt, pictures.map { imageBlock(it.bytes, it.mimeType) }),
    store = false,
    generationConfig = GenerationConfig(thinking, maxOutputTokens),
    responseFormat = ResponseFormat(type = "text", mimeType = "application/json", schema = schema)
)
