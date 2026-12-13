package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.modelReply
import io.github.clacy44.creative.studio.design.layout.plainPath
import io.github.clacy44.creative.studio.design.layout.withoutFill
import io.github.clacy44.creative.studio.design.layout.withoutStances
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking

/**
 * The body of a production in the size that holds the generated photograph, whose pictures the Gemini provider of
 * [picturesApp] makes.
 */
internal const val GENERATING_BODY = "{\"provider\":\"gemini\",\"formatIds\":[\"social-portrait\"]}"

/** The same production that keeps the campaign's design, so that no model is asked. */
internal const val KEEPING_BODY = "{\"provider\":\"gemini\",\"formatIds\":[\"social-portrait\"],\"design\":\"keep\"}"

/**
 * A recorded pack shot (1254x1254) of the seeded Golden Mornings campaign's first product, and a recorded scene of the
 * seeded Larkwell campaign's first.
 */
internal const val PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"
internal const val SCENE_FILE = "examples/larkwell/assets/citrus-sparkling-water/hero.jpg"
internal const val PACK_SHOT_PRODUCT = "hot-cake-mix"
internal const val SCENE_PRODUCT = "citrus-sparkling-water"
internal const val SUMMER_REFRESH = "summer-refresh"

/** What the PICTURES section of a request says of a product that has no photograph for the designer. */
internal const val NO_PHOTOGRAPH_YET = "Product 1 has no photograph yet."

/**
 * A picture provider that answers every call with the recorded photograph in [file]; it counts its calls like any
 * [FakeGenerator].
 */
internal fun recordedGenerator(file: String, onCall: suspend (Int) -> Unit = {}): FakeGenerator {
    val bytes = Files.readAllBytes(Path.of(file))
    return FakeGenerator(onCall = onCall, answer = { _, _ -> bytes })
}

/**
 * A studio on a workspace seeded from the repository's examples with a Gemini key that is [FAKE_KEY] (none when [keys]
 * is false): its picture provider Gemini is [generator] and the placeholder is the real one, its writer of designs is
 * the real [GeminiLayoutWriter] over [scripted] (every build counted in [built]), and its locator of products, when
 * [locate] is given, is the real [GeminiSubjectLocator] over it. Every provider the studio is asked for is noted in
 * [asked]. Nothing can call out.
 */
internal fun picturesApp(
    dir: Path,
    scripted: ScriptedGemini,
    generator: ImageGenerator,
    locate: ScriptedGemini? = null,
    folder: String = "workspace",
    keys: Boolean = true,
    built: AtomicInteger = AtomicInteger(),
    asked: MutableList<GeneratorName?> = CopyOnWriteArrayList(),
    extra: Map<String, String> = emptyMap()
): StudioApp {
    val settings = plainPath + (if (keys) mapOf("GEMINI_API_KEY" to FAKE_KEY) else emptyMap()) + extra
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, photographExamples), settings,
        // recorded before systems (prompt 12 and earlier)
        designSystems = emptyList(),
        generatorFactory = { name, _ ->
            asked += name

            if (name == GeneratorName.PLACEHOLDER || name == null) PlaceholderImageGenerator() else generator
        },
        layoutWriterFactory = { _, model, thinking ->
            built.incrementAndGet()
            GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> scripted.send(body) }.textClient())
        },
        subjectLocatorFactory = locate?.let { located -> { _, model, holdsKey -> GeminiSubjectLocator(model, holdsKey, client = FakeProvider.of { body -> located.send(body) }.textClient()) } }
    )
    app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
    runBlocking { seedIfNeeded(app) }
    return app
}

/**
 * The campaign [campaignId] without the photographs (hero and reference both) of [productIds], so that nothing is
 * chosen for them and the production has to make them.
 */
internal fun StudioApp.withoutPhotographs(campaignId: String, vararg productIds: String) {
    val c = campaigns.require(campaignId)
    campaigns.write(c.copy(media = c.media - productIds.toSet()))
}

/** The part of a request that holds the pictures: from the heading to the next one. */
internal fun picturesSection(request: String): String = request
    .substringAfter("PICTURES\n")
    .substringBefore("\n\nFORMATS, by shape")

private val liveBatch = mapOf(
    1 to "live-batch-arch-product-too-small-in-tall-and-portrait",
    2 to "live-batch-diagonal-panels-over-the-product-in-five-shapes",
    3 to "live-batch-orbit-product-too-small-in-tall-portrait-and-square"
)

/**
 * The recorded answers of the first live batch, one for each candidate: two are refused at the picture stage on the
 * pack shot and the third is saved.
 */
internal fun liveBatchAnswers(): ScriptedGemini = ScriptedGemini { _, input, _ -> liveBatchReply(candidateOf(input)) }

internal fun liveBatchReply(candidate: Int) =
    modelReply(Files.readString(Path.of("src/test/resources/layout-live-batch/${liveBatch.getValue(candidate)}.json")))

/**
 * The pictures' calls of a job: the providerCall events of the image provider, which tell no kind (the writer's and the
 * locator's do).
 */
internal fun Job.imageCalls(): List<JobEvent> = events("providerCall").filter { it.data?.get("kind") == null }

/** The index of the first event of [type] in [stage], or -1. */
internal fun Job.indexOf(type: String, stage: String): Int = events.indexOfFirst { it.type == type && it.stage == stage }

/** The stages that started and finished, in the order they did. */
internal fun Job.stageSequence(): List<Pair<String, String?>> = events
    .filter { it.type == "stageStarted" || it.type == "stageFinished" }
    .map { it.type to it.stage }

/** A job's start and end, with the studio it ran in and what its providers were asked. */
internal class Produced(
    val app: StudioApp,
    val job: Job,
    val scripted: ScriptedGemini,
    val generator: FakeGenerator,
    val built: AtomicInteger,
    val asked: List<GeneratorName?>
)

/**
 * Runs one production of [campaign] on a studio made by [picturesApp] and returns it when it has ended. [ai] makes the
 * campaign one whose design the model makes, the photographs of [removed] are taken away first, [prepare] sees the
 * studio before the production starts, and [then] gets the client afterwards, while the studio still answers.
 */
internal fun produced(
    dir: Path,
    scripted: ScriptedGemini,
    generator: FakeGenerator,
    campaign: String = GOLDEN,
    removed: List<String> = emptyList(),
    ai: Boolean = true,
    body: String = GENERATING_BODY,
    locate: ScriptedGemini? = null,
    folder: String = "workspace",
    keys: Boolean = true,
    extra: Map<String, String> = emptyMap(),
    prepare: (StudioApp) -> Unit = {},
    then: suspend (HttpClient, Produced) -> Unit = { _, _ -> }
): Produced {
    val built = AtomicInteger()
    val asked = CopyOnWriteArrayList<GeneratorName?>()
    val app = picturesApp(dir, scripted, generator, locate, folder, keys, built, asked, extra)

    if (ai)
        app.asAi(campaign)

    removed.forEach { app.withoutPhotographs(campaign, it) }
    prepare(app)
    lateinit var result: Produced
    testApplication {
        application { studioModule(app) }
        val job = app.awaitJob(client.startedProduction(campaign, body))
        result = Produced(app, job, scripted, generator, built, asked)
        then(client, result)
    }
    return result
}

private fun sha256Of(path: Path): String = MessageDigest
    .getInstance("SHA-256")
    .digest(Files.readAllBytes(path))
    .joinToString("") { "%02x".format(it) }

/** Every asset's record and the SHA-256 of each file in its folder, by id. */
internal fun assetFingerprints(app: StudioApp): Map<String, Pair<Asset, Map<String, String>>> = app.assets
    .all()
    .associate { asset ->
        val files = Files.list(app.workspace.assetDir(asset.id)).use { paths -> paths
            .filter(Files::isRegularFile)
            .toList() }
        asset.id to (asset to files.associate { it.fileName.toString() to sha256Of(it) })
    }
