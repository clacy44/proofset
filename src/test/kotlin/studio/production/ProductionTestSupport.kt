package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive

/**
 * The text the fake keys have; no test sends it to a provider, and a test checks that it never appears in a job or an
 * answer.
 */
const val FAKE_KEY = "fake-key-do-not-leak-7f3a"

/**
 * A generator that never leaves the process: it counts its calls, remembers what it was asked, and can wait or fail on
 * cue. [onCall] runs first with the call's number (1 for the first); [failure] may throw instead of answering; [answer]
 * makes the picture it returns.
 */
class FakeGenerator(
    override val id: String = "gemini",
    override val model: String? = "fake-model-1",
    override val usesReference: Boolean = false,
    private val onCall: suspend (Int) -> Unit = {},
    private val failure: (Int) -> Exception? = { null },
    /**
     * The picture the call answers with, from the call's number (1 for the first) and the shape asked for: a recorded
     * photograph when a test needs a real one.
     */
    private val answer: (Int, AspectRatio) -> ByteArray = { number, ratio -> pngBytes(ratio.width / 4, ratio.height / 4, rgb = 0x203080 + number * 0x101010) }
) : ImageGenerator {

    val calls = AtomicInteger()
    val prompts = CopyOnWriteArrayList<String>()
    val references = CopyOnWriteArrayList<Boolean>()

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val number = calls.incrementAndGet()
        prompts += prompt
        references += (reference != null)
        onCall(number)
        failure(number)?.let { throw it }
        return answer(number, ratio)
    }
}

/**
 * A studio on a workspace seeded from [examples], the repository's by default (no seed production), with the real
 * renderer and both provider keys "set" to [FAKE_KEY], and [make] standing in for the pipeline's generators: the real
 * ones are never built, so nothing can call out.
 */
fun providerApp(
    dir: Path,
    keys: Boolean = true,
    key: String = FAKE_KEY,
    folder: String = "workspace",
    examples: Path = examplesFolder,
    make: (GeneratorName) -> ImageGenerator
): StudioApp {
    val settings = if (keys) mapOf("GEMINI_API_KEY" to key, "OPENAI_API_KEY" to key) else emptyMap()
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, examples), settings,
        generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER || name == null) PlaceholderImageGenerator() else make(name) },
        // A production here never asks a model for a design: a studio that did would reach a writer that calls out.
        layoutWriterFactory = { _, _, _ -> error("no layout writer in a production test") }
    )
    runBlocking { seedIfNeeded(app) }
    return app
}

/** Waits (at most [seconds]) until the job has ended and returns it as the runner holds it. */
suspend fun StudioApp.awaitJob(jobId: String, seconds: Long = 300): Job = withTimeout(seconds.seconds) {
    while (jobRunner.find(jobId)?.status?.isActive != false)
        delay(25.milliseconds)

    jobRunner.find(jobId)!!
}

/** Waits until the job has an event of [type], and returns the first. */
suspend fun StudioApp.awaitEvent(jobId: String, type: String, seconds: Long = 60): JobEvent = withTimeout(
    seconds.seconds
) {
    var found: JobEvent? = null

    while (found == null) {
        found = jobRunner.find(jobId)?.events?.firstOrNull { it.type == type }

        if (found == null)
            delay(10.milliseconds)
    }

    found
}

fun JobEvent.field(name: String): String? = data?.get(name)?.jsonPrimitive?.content
