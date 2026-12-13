package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.core.JsonValue
import com.openai.errors.OpenAIInvalidDataException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.statusFailure
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The failure a call that threw [e] comes to, told from the status and the service's error body and never from the
 * SDK's own message, which may quote the reply; null for a failure that is not the provider's reply (a mistake in
 * this code).
 */
internal fun openAiFailureOf(e: Exception): ImageGenerationException? = when (e) {
    is OpenAIServiceException -> statusFailure(OPENAI, e.statusCode(), e.errorBody())
    is OpenAIInvalidDataException -> unreadableReply(OPENAI)
    is OpenAIIoException -> statusFailure(OPENAI, 0)
    else -> null
}

/** The service's reply to a failed request as the JSON of its error object, wrapped as the service wraps it. */
private fun OpenAIServiceException.errorBody(): String {
    val error = body().accept(JsonValueReader)

    return if (error == JsonNull) "" else JsonObject(mapOf("error" to error)).toString()
}

private object JsonValueReader : JsonValue.Visitor<JsonElement> {
    override fun visitNull(): JsonElement = JsonNull

    override fun visitMissing(): JsonElement = JsonNull

    override fun visitBoolean(value: Boolean): JsonElement = JsonPrimitive(value)

    override fun visitNumber(value: Number): JsonElement = JsonPrimitive(value)

    override fun visitString(value: String): JsonElement = JsonPrimitive(value)

    override fun visitArray(values: List<JsonValue>): JsonElement = JsonArray(values.map { it.accept(this) })

    override fun visitObject(values: Map<String, JsonValue>): JsonElement = JsonObject(values.mapValues { it.value.accept(this) })
}
