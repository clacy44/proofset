package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.impl.HttpReply
import io.github.clacy44.creative.pipeline.generate.impl.GeminiDesignLooker
import io.github.clacy44.creative.pipeline.generate.impl.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.impl.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.impl.LOOK_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.impl.LOOK_SYSTEM
import io.github.clacy44.creative.pipeline.generate.impl.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.store.seedIfNeeded
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The answer of a look that sees nothing. */
const val LOOK_NO_FAULTS = """{"faults": []}"""

/** The answer of a look that names [fault] in picture [picture] (the first is the tall one). */
fun lookNames(fault: String, picture: Int = 1) = """{"faults": [{"picture": $picture, "fault": "$fault"}]}"""

/** True for a request that is a look: its standing instructions are the look's. */
fun isLookBody(body: JsonObject): Boolean = body["system_instruction"]?.jsonPrimitive?.content == LOOK_SYSTEM

/**
 * A provider that tells a look from a layout call by the system text of its request and answers each from its own
 * script, counting each kind apart: [looks] gets the number of the look (from 1) and the request, and the layout script
 * gets the number of the layout call (from 1), the input text and the request. [gemini] is the one scripted provider
 * both the writer and the looker send to, so that it also counts what was in flight at once and what began after a 429.
 */
class LookScript(
    private val looks: suspend (n: Int, body: JsonObject) -> HttpReply = { _, _ -> modelReply(LOOK_NO_FAULTS) },
    layout: suspend (n: Int, input: String, body: JsonObject) -> HttpReply = { _, input, _ -> goodAnswerFor(input) }
) {
    val lookCalls = AtomicInteger()
    val layoutCalls = AtomicInteger()
    val gemini = ScriptedGemini { _, input, body ->
        if (isLookBody(body)) looks(lookCalls.incrementAndGet(), body) else layout(layoutCalls.incrementAndGet(), input, body)
    }

    /** The bodies that were looks, in the order they were sent. */
    val lookBodies: List<String> get() = gemini.bodies.filter { isLookBody(kotlinx.serialization.json.Json.parseToJsonElement(it) as JsonObject) }

    /** The requests that were layout calls, in the order they were sent. */
    val layoutBodies: List<String> get() = gemini.bodies.filter { !isLookBody(kotlinx.serialization.json.Json.parseToJsonElement(it) as JsonObject) }
}

/**
 * A studio on a workspace seeded from the repository's examples, whose writer of layouts and looker at finished designs
 * are the real ones over [gemini] (the scripted provider of a [LookScript]), so that nothing can call out. [mode] is
 * the setting GEMINI_LAYOUT_LOOK ("on", "record", "off", or null for none, which is the default of the studio: no test
 * but the one that names the default leaves it out). Every looker the studio builds is counted in [lookers], every
 * writer in [writers]. Its picture providers are the placeholder only.
 */
fun lookApp(
    dir: Path,
    gemini: ScriptedGemini,
    mode: String? = "on",
    key: String? = FAKE_KEY,
    extra: Map<String, String> = emptyMap(),
    timeout: Duration = LAYOUT_CALL_TIMEOUT,
    folder: String = "workspace",
    lookers: AtomicInteger = AtomicInteger(),
    writers: AtomicInteger = AtomicInteger(),
    lookTimeout: Duration = LOOK_CALL_TIMEOUT
): StudioApp {
    val settings = (if (key == null) emptyMap() else mapOf("GEMINI_API_KEY" to key)) + (if (mode == null) emptyMap() else mapOf(LAYOUT_LOOK_SETTING to mode)) + extra
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, photographExamples), settings,
        // recorded before systems (prompt 12 and earlier)
        designSystems = emptyList(),
        generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("a look test builds the placeholder only, not ${name?.flag}") },
        layoutWriterFactory = { _, model, thinking ->
            writers.incrementAndGet()
            GeminiLayoutWriter(model, retryWait = Duration.ZERO, timeout = timeout, thinking = thinking) { body -> gemini.send(body) }
        },
        designLookerFactory = { _, model ->
            lookers.incrementAndGet()
            GeminiDesignLooker(model, retryWait = Duration.ZERO, timeout = lookTimeout) { body -> gemini.send(body) }
        }
    )
    app.layoutDesign.corrections = Corrections().withoutFill()
    runBlocking { seedIfNeeded(app) }
    return app
}
