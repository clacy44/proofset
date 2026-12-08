package io.github.clacy44.creative.pipeline.generate

import com.google.genai.gaos.models.interactions.CreateModelInteraction
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_OUTPUT_TOKENS
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageRequest
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLayoutRequest
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLocateRequest
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLookRequest
import io.github.clacy44.creative.pipeline.generate.openai.openAiRequest
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// The bytes a request is sent as are the SDK's to write. These helpers send a request to a provider of this machine and
// return the body that arrived, so a test pins what a provider would be sent and not what an object holds.

private const val NO_STEPS = """{"status":"completed","steps":[]}"""

// The SDK writes the keys of an object in its own order (the order is not part of any provider's contract). The bodies
// below are read back and written again with the keys in the order the callers' bodies have always had, so that each
// test pins every byte of the content, and only the order is left to the SDK.
private val KEY_ORDER = listOf(
    "model", "system_instruction", "input", "store", "generation_config", "thinking_level", "max_output_tokens",
    "response_format", "type", "text", "mime_type", "data", "aspect_ratio", "image_size", "schema",
    "prompt", "size", "output_format"
)

private fun JsonElement.inKeyOrder(): JsonElement = when (this) {
    is JsonObject -> JsonObject(
        entries.sortedBy { (key, _) -> KEY_ORDER.indexOf(key).takeIf { it >= 0 } ?: KEY_ORDER.size }
            .associate { (key, value) -> key to if (key == "schema") value else value.inKeyOrder() }
    )
    is JsonArray -> JsonArray(map { it.inKeyOrder() })
    else -> this
}

private fun String.inKeyOrder(): String = Json.parseToJsonElement(this).inKeyOrder().toString()

/** The body that the SDK sends for [request], with its keys in the order of the callers' bodies. */
fun wireBodyOf(request: CreateModelInteraction): String = runBlocking {
    val provider = FakeProvider.replying(HttpReply(200, NO_STEPS))
    provider.textClient().interaction(request)
    provider.received.single().body.inKeyOrder()
}

/** The body of a layout request. */
fun geminiLayoutRequestBody(
    model: String,
    system: String,
    prompt: String,
    schema: JsonObject?,
    pictures: List<PromptPicture> = emptyList(),
    thinking: String = DEFAULT_LAYOUT_THINKING,
    maxOutputTokens: Int = MAX_OUTPUT_TOKENS
): String = wireBodyOf(geminiLayoutRequest(model, system, prompt, schema, pictures, thinking, maxOutputTokens))

/** The body of a locate request. */
fun geminiLocateRequestBody(model: String, prompt: String, photograph: ByteArray): String =
    wireBodyOf(geminiLocateRequest(model, prompt, photograph))

/** The body of a look request. */
fun geminiLookRequestBody(model: String, prompt: String, pictures: List<PromptPicture>): String =
    wireBodyOf(geminiLookRequest(model, prompt, pictures))

/** The body of an image request. */
fun geminiImageRequestBody(model: String, prompt: String, ratio: AspectRatio, reference: ReferenceImage? = null): String =
    wireBodyOf(geminiImageRequest(model, prompt, ratio, reference))

/** The body of an OpenAI image request. */
fun openAiRequestBody(model: String, prompt: String, ratio: AspectRatio): String = runBlocking {
    val provider = FakeProvider.replying(HttpReply(200, """{"created":1,"data":[{"b64_json":"AQID"}]}"""))
    provider.openAi().imageData(openAiRequest(model, prompt, ratio))
    provider.received.single().body.inKeyOrder()
}
