package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.plainPath
import io.github.clacy44.creative.studio.design.layout.withoutFill
import io.github.clacy44.creative.studio.design.layout.withoutStances
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.HttpClient
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The first creative sizes a production test asks for: one that the model lays out, and one that follows the standard
 * design it is built on.
 */
const val DESIGN_FORMATS = "\"formatIds\":[\"social-square\",\"leaderboard\"]"

/** The body of a production of the placeholder picture provider, with [extra] after the sizes (a design, say). */
fun placeholderBody(extra: String = ""): String = "{$DESIGN_FORMATS,\"provider\":\"placeholder\"" + (if (extra.isEmpty()) "" else ",$extra") + "}"

/**
 * A studio on a workspace seeded from the repository's examples (no seed production) for the tests of the design stage.
 * Its Gemini key is [key] (none without one), its writer of designs is the real [GeminiLayoutWriter] over [gemini], and
 * every writer the studio builds is counted in [built]. Its picture providers are the placeholder only: any other
 * provider that is asked for fails the test, so nothing can call out, and a production must name the placeholder.
 */
fun designApp(
    dir: Path,
    gemini: ScriptedGemini,
    key: String? = FAKE_KEY,
    folder: String = "workspace",
    built: AtomicInteger = AtomicInteger(),
    extra: Map<String, String> = emptyMap(),
    // On the plain path unless a test says it asks for the studio's own defaults (see [plainPath]).
    pinned: Boolean = true
): StudioApp {
    val settings = (if (pinned) plainPath else emptyMap()) + (if (key == null) emptyMap() else mapOf("GEMINI_API_KEY" to key)) + extra
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, photographExamples), settings,
        // recorded before systems (prompt 12 and earlier)
        designSystems = emptyList(),
        generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("a design test builds the placeholder only, not ${name?.flag}") },
        layoutWriterFactory = { _, model, thinking ->
            built.incrementAndGet()
            GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> gemini.send(body) }.textClient())
        }
    )
    app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
    runBlocking { seedIfNeeded(app) }
    return app
}

/**
 * A provider that answers each candidate of a request with the recorded plan that keeps to the candidate's concept (its
 * family and the color its words sit on): [goodAnswerFor], which the designer accepts for every candidate it asks,
 * whatever the number of the candidate.
 */
fun conceptAnswers() = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }

/** Makes [campaignId] one whose design the model makes. */
fun StudioApp.asAi(campaignId: String, direction: String? = null) {
    campaigns.write(campaigns.require(campaignId).copy(designMode = DesignMode.AI, designDirection = direction))
}

/** Starts a production of [campaignId] and returns the answer. */
suspend fun HttpClient.startProduction(campaignId: String, body: String = placeholderBody()): HttpResponse = postJson(
    "/api/campaigns/$campaignId/produce",
    body
)

/** Starts a production that is expected to be accepted and returns the id of its job. */
suspend fun HttpClient.startedProduction(campaignId: String, body: String = placeholderBody()): String {
    val response = startProduction(campaignId, body)
    check(response.status.value == 202) { "the production was not started: " + response.status + " " + response.bodyAsText() }
    return response.bodyAsText().obj().str("jobId")
}

/** The design block of a production's result. */
fun Job.designBlock(): JsonObject = result?.get("design")?.jsonObject ?: error("the result has no design block: $result")

/** The events of the design stage and of the writer it asks, in the order they happened. */
fun Job.designEvents() = events.filter { it.stage == "design" }
