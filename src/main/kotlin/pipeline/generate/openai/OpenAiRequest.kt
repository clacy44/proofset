package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.core.JsonValue
import com.openai.models.Reasoning
import com.openai.models.ReasoningEffort
import com.openai.models.responses.ResponseCreateParams
import com.openai.models.responses.ResponseFormatTextJsonSchemaConfig
import com.openai.models.responses.ResponseInputImage
import com.openai.models.responses.ResponseInputItem
import com.openai.models.responses.ResponseTextConfig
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

/** The name the plan's schema goes under in a request; the API takes letters, digits, underscores and dashes. */
internal const val PLAN_SCHEMA_NAME = "layout_plan"

/** The name the art direction's schema goes under in a request. */
internal const val DIRECTION_SCHEMA_NAME = "art_direction"

/** The name the cast's schema goes under in a request. */
internal const val CAST_SCHEMA_NAME = "request_cast"

/** The parts every OpenAI text request is made of; the request of each caller is built in its own file. */
internal object OpenAiRequest {
    /** A picture of a request's input: the [bytes] as a data URL under their [mimeType], read at full detail. */
    fun imageBlock(bytes: ByteArray, mimeType: String): ResponseInputImage =
        ResponseInputImage.builder()
            .detail(ResponseInputImage.Detail.HIGH)
            .imageUrl("data:$mimeType;base64," + Base64.getEncoder().encodeToString(bytes))
            .build()

    /**
     * A text request that keeps nothing on the provider's side (store is false; a repair carries the earlier answer in
     * its prompt). [maxOutputTokens] is the answer's budget, the model's reasoning counted, and [thinking] the reasoning
     * effort. The [schema] is sent as a strict JSON schema when there is one, and the [pictures] follow the prompt, one
     * image block each in one user message. The schema goes under [schemaName].
     */
    fun text(
        model: String,
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String,
        maxOutputTokens: Int,
        schema: JsonObject? = null,
        schemaName: String = PLAN_SCHEMA_NAME
    ): ResponseCreateParams {
        val builder = ResponseCreateParams.builder()
            .model(model)
            .instructions(system)
            .store(false)
            .maxOutputTokens(maxOutputTokens.toLong())
            .reasoning(Reasoning.builder().effort(ReasoningEffort.of(thinking)).build())

        if (pictures.isEmpty())
            builder.input(prompt)
        else
            builder.inputOfResponse(listOf(ResponseInputItem.ofMessage(userMessage(prompt, pictures))))

        if (schema != null)
            builder.text(ResponseTextConfig.builder().format(jsonSchema(schema, schemaName)).build())

        return builder.build()
    }

    private fun userMessage(prompt: String, pictures: List<PromptPicture>): ResponseInputItem.Message {
        val message = ResponseInputItem.Message.builder()
            .role(ResponseInputItem.Message.Role.USER)
            .addInputTextContent(prompt)
        pictures.forEach { message.addContent(imageBlock(it.bytes, it.mimeType)) }

        return message.build()
    }

    private fun jsonSchema(schema: JsonObject, schemaName: String): ResponseFormatTextJsonSchemaConfig {
        val body = ResponseFormatTextJsonSchemaConfig.Schema.builder()
        schema.forEach { (key, value) -> body.putAdditionalProperty(key, JsonValue.from(value.toPlain())) }

        return ResponseFormatTextJsonSchemaConfig.builder()
            .name(schemaName)
            .schema(body.build())
            .strict(true)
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
