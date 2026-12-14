package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.openai.OpenAiLayoutWriter
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The job that asks a model for layouts, with OpenAI chosen by the setting LAYOUT_PROVIDER: the writer is the real
 * [OpenAiLayoutWriter] over a scripted server that answers with the recorded plans, so nothing leaves the process.
 */
@Tag("slow")
class LayoutDesignOpenAiTest {
    @TempDir
    lateinit var dir: Path

    /** Every request as the server read it, without its input (which carries the pictures). */
    private val bodies = CopyOnWriteArrayList<JsonObject>()

    /** The text of the request's input: the string itself, or the text blocks of its messages, joined. */
    private fun inputText(input: JsonElement?): String = when (input) {
        is JsonArray -> input.flatMap { it.jsonObject.getValue("content").jsonArray }
            .map { it.jsonObject }
            .filter { it["type"]?.jsonPrimitive?.content == "input_text" }
            .joinToString("") { it.getValue("text").jsonPrimitive.content }
        is JsonPrimitive -> input.content
        else -> ""
    }

    /** The plan a recorded Gemini answer holds, as the text the model wrote. */
    private fun planText(recorded: String): String = Json.parseToJsonElement(recorded).jsonObject.getValue("steps").jsonArray
        .map { it.jsonObject }
        .filter { it["type"]?.jsonPrimitive?.content == "model_output" }
        .flatMap { it.getValue("content").jsonArray }
        .joinToString("") { it.jsonObject.getValue("text").jsonPrimitive.content }

    private fun responses(text: String) = HttpReply(200, buildJsonObject {
        put("id", "resp_1")
        put("object", "response")
        put("created_at", 1)
        put("status", "completed")
        put("output", buildJsonArray {
            add(buildJsonObject {
                put("type", "message")
                put("id", "msg_1")
                put("status", "completed")
                put("role", "assistant")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "output_text"); put("text", text); put("annotations", buildJsonArray { }) }) })
            })
        })
        put("usage", buildJsonObject {
            put("input_tokens", 1000)
            put("output_tokens", 2500)
            put("output_tokens_details", buildJsonObject { put("reasoning_tokens", 500) })
            put("total_tokens", 3500)
        })
    }.toString())

    private fun app(vararg settings: Pair<String, String>): StudioApp {
        val provider = FakeProvider.of { body ->
            val request = Json.parseToJsonElement(body).jsonObject
            bodies += JsonObject(request - "input")
            val input = inputText(request["input"])
            responses(planText(recordedFor(input, "good-split-window").body))
        }
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, photographExamples),
            plainPath + mapOf(*settings),
            designSystems = emptyList(),
            openAiLayoutWriterFactory = { _, model, thinking -> OpenAiLayoutWriter(model, thinking = thinking, client = provider.openAiText()) }
        )
        app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
        runBlocking { seedIfNeeded(app) }

        return app
    }

    @Test
    fun `a design made with the OpenAI writer says OpenAI and its model in the events, the file, the list and the providers list`() = testApplication {
        val app = app("OPENAI_API_KEY" to FAKE_KEY, "LAYOUT_PROVIDER" to "openai")
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val started = job.events("stageStarted").first()
        assertEquals("Asking OpenAI for 1 layout.", started.message)
        assertEquals("openai", started.data!!.getValue("provider").jsonPrimitive.content)
        assertEquals("gpt-6.2-sol", started.data.getValue("model").jsonPrimitive.content)
        val calls = job.events("providerCall")
        assertTrue(calls.isNotEmpty())
        calls.forEach { call ->
            assertEquals("openai", call.data!!.getValue("provider").jsonPrimitive.content)
            assertEquals("gpt-6.2-sol", call.data.getValue("model").jsonPrimitive.content)
            assertEquals("medium", call.data.getValue("thinkingLevel").jsonPrimitive.content)
        }
        val first = calls.first().data!!
        assertEquals(1000, first.getValue("inputTokens").jsonPrimitive.content.toInt())
        assertEquals(500, first.getValue("thoughtTokens").jsonPrimitive.content.toInt())
        assertTrue(calls.first().message.startsWith("OpenAI returned a layout in "), calls.first().message)

        val made = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val provenanceText = withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("layouts/$made.json")) }
        val provenance = studioJson.parseToJsonElement(provenanceText).jsonObject.getValue("provenance").jsonObject
        assertEquals("openai", provenance.str("provider"))
        assertEquals("gpt-6.2-sol", provenance.str("model"))
        val listed = client.getJson("/api/layouts?campaignId=$GOLDEN").getValue("items").jsonArray.map { it.jsonObject }.single { it.str("id") == made }
        assertEquals("openai", listed.str("provider"))
        assertEquals("gpt-6.2-sol", listed.str("model"))
        val answerText = withContext(Dispatchers.IO) {
            val answer = Files.list(app.workspace.root.resolve("layouts/answers")).use { files -> files.toList() }.first()
            Files.readString(answer)
        }
        val file = studioJson.parseToJsonElement(answerText).jsonObject
        assertEquals("openai", file.str("provider"))
        assertEquals("gpt-6.2-sol", file.str("model"))

        val providers = studioJson.parseToJsonElement(client.getText("/api/providers")).jsonArray.map { it.jsonObject }.associateBy { it.str("id") }
        assertEquals("gpt-6.2-sol", providers.getValue("openai").str("layoutModel"))
        assertEquals(true, providers.getValue("openai").getValue("writesLayouts").jsonPrimitive.content.toBoolean())
        assertEquals(false, providers.getValue("gemini").getValue("writesLayouts").jsonPrimitive.content.toBoolean())
        val sent = bodies.first()
        assertEquals("gpt-6.2-sol", sent.str("model"))
        assertEquals("false", sent.getValue("store").jsonPrimitive.content)
        assertEquals("json_schema", sent.getValue("text").jsonObject.getValue("format").jsonObject.str("type"))
    }

    @Test
    fun `a model and a level named in the OpenAI settings are the writer's, and a request names its writer`() = testApplication {
        val app = app(
            "OPENAI_API_KEY" to FAKE_KEY,
            "LAYOUT_PROVIDER" to "openai",
            "OPENAI_LAYOUT_MODEL" to "gpt-6-luna",
            "OPENAI_LAYOUT_THINKING" to "high"
        )
        application { studioModule(app) }
        assertEquals(
            "Not available: set GEMINI_API_KEY in the .env file and restart the studio.",
            assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"provider\":\"gemini\"}"),
                HttpStatusCode.Conflict,
                "provider_unavailable"
            ).str("message")
        )
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"provider\":\"openai\"}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("gpt-6-luna", job.events("stageStarted").first().data!!.getValue("model").jsonPrimitive.content)
        assertEquals("high", bodies.first().getValue("reasoning").jsonObject.str("effort"))
    }

    @Test
    fun `a request that names OpenAI is written by OpenAI when no setting names it and both keys are set`() = testApplication {
        val app = app("GEMINI_API_KEY" to FAKE_KEY, "OPENAI_API_KEY" to FAKE_KEY, "OPENAI_LAYOUT_MODEL" to "gpt-6-luna")
        application { studioModule(app) }

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"provider\":\"openai\"}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val started = job.events("stageStarted").first().data!!

        assertEquals("openai", started.getValue("provider").jsonPrimitive.content)
        assertEquals("gpt-6-luna", started.getValue("model").jsonPrimitive.content)
        assertEquals("gpt-6-luna", bodies.first().str("model"), "the OpenAI server received the request")
    }

    @Test
    fun `with openai chosen and no OpenAI key nothing is asked, as with Gemini and no Gemini key`() = testApplication {
        val app = app("GEMINI_API_KEY" to FAKE_KEY, "LAYOUT_PROVIDER" to "openai")
        application { studioModule(app) }
        val refusal = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"),
            HttpStatusCode.Conflict,
            "provider_unavailable"
        )
        assertEquals("Not available: set OPENAI_API_KEY in the .env file and restart the studio.", refusal.str("message"))
        assertEquals(emptyList(), bodies.toList())
    }
}
