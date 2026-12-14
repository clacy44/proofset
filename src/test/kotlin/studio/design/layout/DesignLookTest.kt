package io.github.clacy44.creative.studio.design.layout

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiDesignLooker
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_SYSTEM
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.lookPrompt
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.DesignDue
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.dueByClock
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.look.LOOK_NO_FAULTS
import io.github.clacy44.creative.studio.design.look.LookScript
import io.github.clacy44.creative.studio.design.look.lookApp
import io.github.clacy44.creative.studio.design.look.lookNames
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.placeholderBody
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.statement.bodyAsText
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory

private fun layoutFileOf(app: StudioApp, id: String): MadeLayout =
    studioJson.decodeFromString(
        MadeLayout.serializer(),
        Files.readString(app.workspace.root.resolve("layouts/$id.json"))
    )

/** What a look saw, as the page is told: the tall picture of the half-page, with the fault the first test picks. */
private const val OVER_PRODUCT_TALL = "Layout 1 was looked at in 3 sizes and these faults were seen: something is drawn over the product (Half-page)."

private const val CALM_ROUND = "src/main/resources/layouts/systems/calm-round.json"

private const val KEPT_AS_PASSED = "so the layout stays as it passed the checks."

/**
 * A writer that is [inner] and runs [onModel] each time its model is read: the design stage reads it to announce itself,
 * which is after the job was accepted and before the designer asks for anything.
 */
private class AnnouncingWriter(
    private val inner: LayoutWriter,
    private val onModel: () -> Unit
) : LayoutWriter by inner {

    override val model: String
        get() {
            onModel()

            return inner.model
        }
}

/**
 * A looker whose look fails with an ordinary exception, the way a defect in a provider's code would: no [LookResult],
 * which the seam promises. It counts its looks in [looks].
 */
private class ThrowingLooker(
    private val message: String,
    val looks: AtomicInteger = AtomicInteger()
) : DesignLooker {

    override val id = "gemini"
    override val model = "gemini-test-throws"
    override val thinkingLevel = LOOK_THINKING

    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult {
        looks.incrementAndGet()
        throw IllegalStateException(message)
    }
}

/**
 * Every line the "studio" logger and the root logger take from the moment it is made until [detach]: what a log file or
 * a console would hold (the formatted message, its arguments, and the text of its throwable and the causes of that). A
 * test that has made one detaches it.
 */
private class LogCapture {
    private val appender = ListAppender<ILoggingEvent>().also { it.start() }
    private val loggers = listOf("studio", Logger.ROOT_LOGGER_NAME).map { LoggerFactory.getLogger(it) as Logger }

    init {
        loggers.forEach { it.addAppender(appender) }
    }

    private fun textOf(throwable: IThrowableProxy?): String = if (throwable == null) "" else throwable.className + ": " + throwable.message + "\n" + textOf(throwable.cause)

    /** The lines, each once: a line that both loggers take is in the one appender twice. */
    val lines: List<String> get() = appender.list.toList().map { it.formattedMessage + " " + it.argumentArray.orEmpty().joinToString(" ") + " " + textOf(it.throwableProxy) }.distinct()

    fun detach() {
        loggers.forEach { it.detachAppender(appender) }
        appender.stop()
    }
}

/** The sentence a repair is told for the tall picture's fault of something drawn over the product. */
private const val TALL_OVER_PRODUCT_SENTENCE =
    "tall picture (Half-page 300x600): seen as drawn, a shape, line, badge or logo lies over the product; keep it: slide it along its edge or shrink it until it clears the product, or move the window; lay it behind the picture or leave it out only when none of these clears the product"

/**
 * The designer looks at a design that passed every check, once, before it saves it, and asks for one mended layout when
 * the look names a fault. Every provider is scripted: the writer of layouts and the looker answer from [LookScript], so
 * nothing can call out. Each test names the look mode it needs, so no test here depends on the default but the one that
 * names it. The campaign is the seeded Golden Mornings one: a request for one layout asks for the arch family, whose
 * recorded answer passes.
 */
@Tag("slow")
class DesignLookTest {
    @TempDir
    lateinit var dir: Path

    /** One job of the designer run to its end on a studio of its own. */
    private class Run(
        val app: StudioApp,
        val job: Job,
        val script: LookScript
    ) {

        val saved get() = job.events("layoutSaved")
        val looked get() = job.events("layoutLooked")
        fun calls(kind: String) = job.events("providerCall").filter { it.data?.str("kind") == kind }
        fun layoutFile(i: Int = 0): MadeLayout = layoutFileOf(app, saved[i].data!!.str("layoutId"))
        fun answerPath(n: Int, index: Int = 1): Path = app.workspace.root.resolve(
            "layouts/answers/${job.id}-$index-$n.json"
        )
        fun answer(n: Int, index: Int = 1): LayoutAnswerFile = studioJson.decodeFromString(
            LayoutAnswerFile.serializer(),
            Files.readString(answerPath(n, index))
        )
        fun files(): List<Pair<String, String>> = listOf("jobs", "layouts").flatMap { folder ->
            val root = app.workspace.root.resolve(folder)

            if (Files.isDirectory(root)) Files.walk(root).use { walk -> walk.filter { Files.isRegularFile(it) }.toList() } else emptyList()
        }.map { it.toString() to Files.readString(it) }
    }

    private fun run(
        script: LookScript,
        mode: String? = "on",
        count: Int = 1,
        extra: Map<String, String> = emptyMap(),
        folder: String = "workspace",
        body: String = "{\"count\":$count}",
        prepare: (StudioApp) -> Unit = {}
    ): Run {
        val app = lookApp(dir.resolve(folder), script.gemini, mode, extra = extra, folder = "w")
        prepare(app)
        lateinit var job: Job
        testApplication {
            application { studioModule(app) }
            job = app.awaitJob(client.startLayouts(GOLDEN, body))
        }
        return Run(app, job, script)
    }

    /** The recorded plan of the family a request asks for, which passes every check. */
    private fun passing(input: String) = recordedText("good-" + conceptOf(input) + "-golden")

    /**
     * The arch plan with the tall badge turned a little: a mended layout that differs from the one that passed in the
     * tall shape only.
     */
    private fun mendedTall(input: String) = passing(input)
        .also { check(conceptOf(input) == "arch") { "the first candidate of this campaign is an arch" } }
        .replaceFirst("\"tilt\":-4", "\"tilt\":-2")

    /**
     * The same, with the tilt of every shape's badge changed: a mended layout that also changes shapes the look did not
     * name.
     */
    private fun mendedEverywhere(input: String) = passing(input).replace("\"tilt\":-4", "\"tilt\":-2")

    /**
     * The arch plan with the tall legal line narrowed, which is still a plan that passes every check but leaves out
     * more of the words.
     */
    private fun mendedWorse(input: String) =
        passing(input).replaceFirst(
            "\"legal\":{\"area\":{\"x\":0,\"y\":6,\"w\":7,\"h\":1}}",
            "\"legal\":{\"area\":{\"x\":0,\"y\":6,\"w\":4,\"h\":1}}"
        )

    private fun isRepairOfLook(input: String) = "was then looked at as finished pictures" in input

    /**
     * A script whose look names [fault] in the tall picture and whose repair answers [repair] (the studio's own plan
     * when it is not a mended one).
     */
    private fun naming(
        fault: String = "overProduct",
        picture: Int = 1,
        repair: suspend (String) -> HttpReply = { input -> modelReply(mendedTall(input)) }
    ) = LookScript(
        looks = { _, _ -> modelReply(lookNames(fault, picture)) },
        layout = { _, input, _ -> if (isRepairOfLook(input)) repair(input) else goodAnswerFor(input) }
    )

    /** The plan the same job saves with no look: what the designer saves when nothing is wrong. */
    private fun passedPlan(): JsonObject = run(LookScript(), mode = "off", folder = "baseline").layoutFile().plan

    /**
     * One job of the designer run to its end on a studio whose looker is [looker], with the real writer over a scripted
     * provider that never looks.
     */
    private fun runWith(looker: DesignLooker): Run {
        val script = LookScript()
        val app = StudioApp(
            StudioConfig(dir.resolve("throws").resolve("w"), DEFAULT_PORT, null, photographExamples),
            plainPath + mapOf("GEMINI_API_KEY" to FAKE_KEY, LAYOUT_LOOK_SETTING to "on"),
            // recorded before systems (prompt 12 and earlier)
            designSystems = emptyList(),
            generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("a look test builds the placeholder only, not ${name?.flag}") },
            layoutWriterFactory = { _, model, thinking ->
                GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> script.gemini.send(body) }.textClient())
            },
            designLookerFactory = { _, _ -> looker }
        )
        app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
        runBlocking { seedIfNeeded(app) }
        lateinit var job: Job
        testApplication {
            application { studioModule(app) }
            job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        }
        return Run(app, job, script)
    }

    // ---- the seam ----

    @Test
    fun `the default look mode is on, it is decided in the one function layoutLookMode, and a word that is not a mode is off`() {
        val script = LookScript()
        assertEquals(
            LookMode.ON,
            lookApp(dir.resolve("default"), script.gemini, mode = null).providerService.layoutLookMode(),
            "the default, named"
        )

        for ((word, mode) in listOf(
            "on" to LookMode.ON,
            "ON" to LookMode.ON,
            " On " to LookMode.ON,
            "record" to LookMode.RECORD,
            " Record\t" to LookMode.RECORD,
            "off" to LookMode.OFF,
            "OFF" to LookMode.OFF,
            "" to LookMode.ON,
            "  " to LookMode.ON,
            "yes" to LookMode.OFF,
            "true" to LookMode.OFF,
            "recording" to LookMode.OFF,
            "0" to LookMode.OFF
        )) {
            val folder = dir.resolve("w-${word.length}-${mode.name}-${word.hashCode()}")
            val app = lookApp(folder, script.gemini, mode = word)
            assertEquals(mode, app.providerService.layoutLookMode(), "the word '$word'")
        }
    }

    @Test
    fun `a looker exists only where a layout writer does, so there is none without a key, none for a model name that cannot be sent, none for a studio built with no factory, none with the look off or a word that is not a mode`() {
        val script = LookScript()
        val built = AtomicInteger()
        val noKey = lookApp(dir.resolve("none"), script.gemini, key = null, lookers = built)
        assertNull(noKey.providerService.designLookerFor())
        val notAModel = mapOf("GEMINI_LAYOUT_MODEL" to "Not A Model!")
        val badModel = lookApp(dir.resolve("model"), script.gemini, extra = notAModel, lookers = built)
        assertNull(badModel.providerService.designLookerFor())
        val lookOn = mapOf(LAYOUT_LOOK_SETTING to "on")
        val noFactory = layoutApp(dir.resolve("factory"), script.gemini, extra = lookOn)
        assertNull(noFactory.providerService.designLookerFor(), "no factory, no looker, whatever the key and the setting")

        for (word in listOf("off", "OFF", "yes", "maybe")) {
            val offApp = lookApp(dir.resolve("off-$word"), script.gemini, mode = word, lookers = built)
            assertNull(offApp.providerService.designLookerFor(), word)
        }

        assertEquals(0, built.get(), "none of these built a looker")

        for (word in listOf("on", "record")) {
            val looker = assertNotNull(
                lookApp(
                    dir.resolve("on-$word"),
                    script.gemini,
                    mode = word,
                    extra = mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2"),
                    lookers = built
                ).providerService.designLookerFor(),
                word
            )
            assertEquals("gemini-test-2", looker.model, "the layout writer's model setting")
            assertEquals(LOOK_THINKING, looker.thinkingLevel)
            assertEquals("gemini", looker.id)
        }

        assertEquals(2, built.get(), "one build for each call")
        assertEquals(0, script.gemini.calls.get(), "building a looker sends nothing")
    }

    @Test
    fun `a standard production and a kept design build no looker and send no look, and a production that asks the model looks at each design that passed once`() = testApplication {
        val script = LookScript()
        val lookers = AtomicInteger()
        val writers = AtomicInteger()
        val app = lookApp(dir, script.gemini, "on", lookers = lookers, writers = writers)
        application { studioModule(app) }

        for (design in listOf(null, "keep", "auto")) {
            val body = if (design == null) placeholderBody() else placeholderBody("\"design\":\"$design\"")
            val job = app.awaitJob(client.startedProduction(GOLDEN, body))
            assertEquals(JobStatus.SUCCEEDED, job.status, "$design: ${job.error}")
        }

        assertEquals(0, writers.get())
        assertEquals(0, lookers.get(), "a standard design, a kept one and the default build no looker")
        assertEquals(0, script.gemini.calls.get())

        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, writers.get())
        assertEquals(1, lookers.get())
        val saved = job.events("layoutSaved")
        assertTrue(saved.isNotEmpty(), job.events.map { it.type + ": " + it.message }.toString())
        assertEquals(saved.size, script.lookCalls.get(), "each design that passed was looked at once")
        assertEquals(saved.size, job.events("layoutLooked").size)
        assertEquals(saved.size, script.layoutCalls.get(), "and no layout was asked for again")
        assertEquals(
            saved.map { it.number("index") }.sorted(),
            job.events("layoutLooked").map { it.number("index") }.sorted()
        )

        // The campaign now has a made design: a production that keeps it, and the default, which keeps a usable one,
        // ask for no design and so build and send nothing.
        val before = script.gemini.calls.get()

        for (design in listOf("keep", null)) {
            val body = if (design == null) placeholderBody() else placeholderBody("\"design\":\"$design\"")
            val kept = app.awaitJob(client.startedProduction(GOLDEN, body))
            assertEquals(JobStatus.SUCCEEDED, kept.status, "$design: ${kept.error}")
            assertEquals(emptyList(), kept.events("layoutLooked"), design)
        }

        assertEquals(1, lookers.get(), "a kept design builds no looker")
        assertEquals(before, script.gemini.calls.get(), "a kept design sends no request")
    }

    @Test
    fun `a production keeps the look mode it was accepted with when the setting is saved before its design stage starts`() = testApplication {
        val script = LookScript()
        val settings = ConcurrentHashMap(plainPath + mapOf("GEMINI_API_KEY" to FAKE_KEY, LAYOUT_LOOK_SETTING to "on"))
        val announced = AtomicInteger()
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, photographExamples),
            settings,
            designSystems = emptyList(),
            generatorFactory = { _, _ -> PlaceholderImageGenerator() },
            layoutWriterFactory = { _, model, thinking ->
                val real = GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> script.gemini.send(body) }.textClient())

                AnnouncingWriter(real) {
                    announced.incrementAndGet()
                    settings[LAYOUT_LOOK_SETTING] = "off"
                }
            },
            designLookerFactory = { _, model ->
                GeminiDesignLooker(model, timeout = LOOK_CALL_TIMEOUT, client = FakeProvider.of { body -> script.gemini.send(body) }.textClient())
            }
        )
        app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
        seedIfNeeded(app)
        application { studioModule(app) }
        app.asAi(GOLDEN)

        val job = app.awaitJob(client.startedProduction(GOLDEN))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertTrue(announced.get() > 0, "the setting was saved after the job was accepted")
        assertEquals(LookMode.OFF, app.providerService.layoutLookMode())
        val saved = job.events("layoutSaved")
        assertTrue(saved.isNotEmpty(), job.events.map { it.type + ": " + it.message }.toString())
        assertEquals(saved.size, script.lookCalls.get(), "each design was looked at, as the job was accepted with the look on")
        assertEquals(saved.size, job.events("layoutLooked").size)
    }

    @Test
    fun `a revision sends no look, emits no layoutLooked, and its provenance has no look`() = testApplication {
        val script = LookScript(layout = { _, _, _ -> modelReply(recordedText("good-arch-golden")) })
        val app = lookApp(dir, script.gemini, "on")
        application { studioModule(app) }
        val source = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")
        val job = app.awaitJob(
            client.startLayouts(
                GOLDEN,
                "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
            )
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, script.layoutCalls.get())
        assertEquals(0, script.lookCalls.get(), "a revision carries a person's direction, which a repair could undo: no look")
        assertEquals(emptyList(), job.events("layoutLooked"))
        assertEquals(emptyList(), job.events("providerCall").filter { it.data?.str("kind") == "look" })
        val made = layoutFileOf(app, job.events("layoutSaved").single().data!!.str("layoutId"))
        assertNull(made.provenance.look)
        assertFalse(
            "\"look\"" in withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("layouts/${made.id}.json")) },
            "the file has no look field at all"
        )
    }

    @Test
    fun `with GEMINI_LAYOUT_PICTURE off, and with no real photograph, no look is sent and the design is saved as it is without a look`() {
        val off = run(
            LookScript(),
            extra = mapOf(LAYOUT_PICTURE_SETTING to "off"),
            folder = "picture-off",
            prepare = { it.unsplit() }
        )
        assertEquals(JobStatus.SUCCEEDED, off.job.status, off.job.error)
        assertEquals(0, off.script.lookCalls.get())
        assertEquals(emptyList(), off.looked)
        assertNull(off.layoutFile().provenance.look)
        assertEquals(1, off.script.layoutCalls.get())

        val none = run(LookScript(), folder = "no-photograph", prepare = { app ->
            app.unsplit()
            val campaign: Campaign = app.campaigns.require(GOLDEN)
            app.campaigns.write(campaign.copy(media = campaign.media.mapValues { it.value.copy(heroAssetId = null) }))
        })
        assertEquals(JobStatus.SUCCEEDED, none.job.status, none.job.error)
        assertEquals(0, none.script.lookCalls.get(), "no photograph was sent, so nothing is drawn for the model to look at")
        assertEquals(emptyList(), none.looked)
        assertNull(none.layoutFile().provenance.look)
    }

    // ---- what is sent ----

    @Test
    fun `the look request is worded as the recorded one, holds the three pictures in the order half-page, portrait, square as PNG of 384 by 768, 614 by 768 and 768 by 768, and no campaign word`() {
        val key = FAKE_KEY
        val r = run(LookScript(), prepare = { app ->
            val c = app.campaigns.require(GOLDEN)
            app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(subheadline = "a subheadline with $key in it", legal = "legal words with $key in them") }))
        })
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        val body = Json.parseToJsonElement(r.script.lookBodies.single()).jsonObject
        assertEquals(setOf("model", "system_instruction", "input", "store", "generation_config", "response_format"), body.keys)
        assertEquals(LOOK_SYSTEM, body.getValue("system_instruction").jsonPrimitive.content)
        val input = body.getValue("input").jsonArray.map { it.jsonObject }
        assertEquals(listOf("text", "image", "image", "image"), input.map { it.getValue("type").jsonPrimitive.content })
        val sizes = listOf("Half-page 300x600", "Portrait social 1080x1350", "Square social 1080x1080")
        assertEquals(lookPrompt(sizes), input[0].getValue("text").jsonPrimitive.content)
        assertEquals(Files.readString(Path.of("src/test/resources/look-prompts/look-user-three-sizes.txt")), input[0].getValue("text").jsonPrimitive.content)
        assertEquals(listOf("image/png", "image/png", "image/png"), input.drop(1).map { it.getValue("mime_type").jsonPrimitive.content })
        val dims = input.drop(1).map { block -> Base64.getDecoder().decode(block.getValue("data").jsonPrimitive.content).let { ImageIO.read(it.inputStream()).let { image -> image.width to image.height } } }
        assertEquals(listOf(384 to 768, 614 to 768, 768 to 768), dims)
        val generation = body.getValue("generation_config").jsonObject
        assertEquals("low", generation.getValue("thinking_level").jsonPrimitive.content)
        assertEquals(8192, generation.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        assertEquals(
            setOf("type", "mime_type"),
            body.getValue("response_format").jsonObject.keys,
            "JSON as the answer's type and no schema"
        )
        // Nothing of the campaign is in the request's text: the key placed in the subheadline and the legal text, the
        // message, the brand and the product are not.
        val text = input[0].getValue("text").jsonPrimitive.content

        for (word in listOf(key, "Make mornings golden", "MigaSol", "Hot Cake Mix", "Golden Mornings"))
            assertFalse(word in text, word)

        assertFalse(key in r.script.lookBodies.single(), "the key is nowhere in the request")
    }

    // ---- what is saved ----

    @Test
    fun `a clean look saves the same plan, proof and name as the same job with no looker, and only provenance look, the new events and the look answer file differ`() {
        val without = run(LookScript(), mode = "off", folder = "without")
        val clean = run(LookScript(), folder = "clean")
        assertEquals(JobStatus.SUCCEEDED, clean.job.status, clean.job.error)
        val a = without.layoutFile()
        val b = clean.layoutFile()
        assertEquals(a.plan, b.plan)
        assertEquals(a.name, b.name)
        assertEquals(a.idea, b.idea)
        // The digest is the template's, which holds the layout's id: an id of its own for each job.
        assertEquals(a.proof.copy(templateDigest = null), b.proof.copy(templateDigest = null))
        assertEquals(a.status, b.status)
        assertEquals(
            a.provenance.copy(jobId = null, createdAt = "", look = null),
            b.provenance.copy(jobId = null, createdAt = "", look = null)
        )
        assertNull(a.provenance.look)
        assertEquals("clean", b.provenance.look?.outcome)
        assertEquals(emptyList(), b.provenance.look?.faults)
        assertEquals(1, b.provenance.attempts)

        fun counts(job: Job) = job.events.groupingBy { it.type }.eachCount()
        val extra = counts(clean.job).mapValues { (type, n) -> n - (counts(without.job)[type] ?: 0) }.filterValues { it != 0 }
        assertEquals(
            mapOf("providerCall" to 1, "layoutLooked" to 1),
            extra,
            "the look adds its one providerCall and its one layoutLooked, and nothing else"
        )
        assertEquals(listOf("clean"), clean.looked.map { it.data!!.str("outcome") })
        assertEquals("Layout 1 was looked at in 3 sizes and no fault was seen.", clean.looked.single().message)
        assertEquals(JsonArray(emptyList()), clean.looked.single().data!!.getValue("faults"))
        assertTrue(
            clean.job.events.indexOf(clean.looked.single()) < clean.job.events.indexOf(clean.saved.single()),
            "layoutLooked comes before layoutSaved"
        )
        assertEquals(1, clean.saved.single().number("attempts"))
        assertEquals("clean", clean.saved.single().data!!.str("look"))
        assertFalse(without.saved.single().data!!.containsKey("look"), "an event of a job with no look is as it was")
        val file = clean.answer(2)
        assertEquals("look", file.kind)
        assertEquals("clean", file.outcome)
        assertEquals("""{"faults":[]}""", file.answer)
        assertEquals(
            listOf("look 1: Half-page 300x600", "look 2: Portrait social 1080x1350", "look 3: Square social 1080x1080"),
            file.pictures
        )
        assertEquals("jsonOnly", file.schemaMode)
        assertEquals(LOOK_THINKING, file.thinkingLevel)
        assertEquals(2, file.promptVersion)
        assertEquals(
            lookPrompt(listOf("Half-page 300x600", "Portrait social 1080x1350", "Square social 1080x1080")),
            file.userPrompt
        )
        assertFalse(Files.exists(clean.answerPath(3)), "no repair, no second file")
    }

    @Test
    fun `no byte, Base64 text, asset id, path or key of a render or a photograph is in any event, answer file, layout file, job file or result of a job that looked and mended`() {
        val logs = LogCapture()
        val control = "log capture control"

        val r = try {
            serverLog.error(control)
            run(naming(), prepare = { app ->
                val c = app.campaigns.require(GOLDEN)
                app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(subheadline = "subheadline $FAKE_KEY", legal = "legal $FAKE_KEY") }))
            })
        } finally {
            logs.detach()
        }

        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals("mended", r.layoutFile().provenance.look?.outcome)
        val looks = r.script.gemini.pictures[1].map { it.bytes }
        assertEquals(3, looks.size, "the three renders of the one look")
        val sent = looks + r.script.gemini.pictures[2].first().bytes
        val encoded = sent.map { Base64.getEncoder().encodeToString(it) }
        assertTrue(encoded.all { it.length > 1000 }, "the renders are real pictures")
        val assets = r.app.campaigns.require(GOLDEN).media.values.mapNotNull { it.heroAssetId }
        assertTrue(assets.isNotEmpty())
        val kept = r.files() + ("the job" to studioJson.encodeToString(Job.serializer(), r.job))
        assertTrue(kept.size >= 6, kept.map { it.first }.toString())
        val forbidden = encoded.flatMap { listOf(it, it.take(64), it.take(200)) } + assets + listOf(
            "hero.jpg", r.app.workspace.root.toString().replace('\\', '/'), examplesFolderText(), "iVBORw0KGgo", FAKE_KEY
        )

        for ((name, text) in kept)
            for (piece in forbidden)
                assertFalse(piece in text.replace('\\', '/'), "$name holds ${piece.take(40)}")

        // The log lines of the run, which the test captured, hold none of it either (the first line is the one the test
        // wrote, so a capture that saw nothing fails here).
        val lines = logs.lines
        assertTrue(control in lines.first(), "positive control: the capture saw the line the test wrote: $lines")

        for (line in lines)
            for (piece in forbidden)
                assertFalse(piece in line.replace('\\', '/'), "a log line holds ${piece.take(40)}: ${line.take(120)}")
    }

    private fun examplesFolderText() = examplesFolder.toString().replace('\\', '/')

    // ---- a 429 ----

    @Test
    fun `a 429 to the look is one request, no repair, and no later call of the job, and the design is saved as it passed`() {
        val script = LookScript(looks = { _, _ -> HttpReply(429, """{"error":{"message":"quota"}}""") })
        val r = run(script, count = 1)
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(1, script.lookCalls.get(), "a 429 is sent once: exactly one HTTP request")
        assertEquals(1, script.layoutCalls.get(), "no repair")
        assertEquals(List(2) { false }, script.gemini.beganAfterRateLimit.toList())
        val look = r.calls("look").single().data!!
        assertEquals("false", look.getValue("ok").jsonPrimitive.content)
        assertEquals("Gemini returned HTTP 429", look.str("error"))
        assertEquals("notLooked", r.layoutFile().provenance.look?.outcome)
        assertEquals("limited", r.layoutFile().provenance.look?.reason)
        assertEquals("Layout 1 could not be looked at, so it stays as it passed the checks. Gemini is limiting requests.", r.looked.single().message)
        assertEquals(passedPlan(), r.layoutFile().plan)
        val file = r.answer(2)
        assertEquals(listOf("limited", ""), listOf(file.outcome, file.answer))
        assertEquals(listOf("Gemini returned HTTP 429"), file.problems)
    }

    @Test
    fun `a 429 to a look stops the looks that have not begun, and every design that passed is saved as it passed`() {
        // The answers of layouts 2 and 3 are held until the job has told the look of layout 1 (its 429), so their own
        // looks are due only after the job knows of the 429: the rule, not the timing, keeps them from being sent.
        lateinit var studio: StudioApp
        val script = LookScript(
            looks = { _, _ -> HttpReply(429, "{}") },
            layout = { _, input, _ ->
                if (candidateOf(input) != 1)
                    withTimeout(60.seconds) {
                        while (studio.jobRunner.forCampaign(GOLDEN).none { job ->
                                job.events("providerCall").any { it.data?.str("kind") == "look" }
                            })
                            delay(10.milliseconds)
                    }

                goodAnswerFor(input)
            }
        )
        val r = run(script, count = 3, prepare = { studio = it })
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(1, script.lookCalls.get(), "only the look of layout 1 was sent: the 429 stopped the others")
        assertTrue(r.calls("look").none { it.number("layout") == 3 }, "no look was sent for layout 3")
        assertEquals(script.lookCalls.get(), r.calls("look").size, "one request for each look")
        assertEquals(3, script.layoutCalls.get())
        assertEquals(
            List(script.gemini.calls.get()) { false },
            script.gemini.beganAfterRateLimit.toList(),
            "no call of either kind began after the 429 came back"
        )
        assertEquals(3, r.saved.size)

        for (i in r.saved.indices)
            assertEquals("notLooked", r.layoutFile(i).provenance.look?.outcome)
    }

    @Test
    fun `a design whose look is still running when the budget runs out is saved as it passed and adopted`() = testApplication {
        val script = LookScript(looks = { _, _ -> awaitCancellation() })
        val app = lookApp(dir, script.gemini, "on")
        app.layoutDesign.designBudget = 1.seconds
        app.layoutDesign.designLanding = 300.milliseconds
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val design = job.events.single { it.type == "stageFinished" && it.stage == "design" }.data!!
        assertEquals("made", design.str("outcome"))
        assertEquals("stopped", layoutFileOf(app, design.str("templateId")).provenance.look?.outcome)
        assertEquals(emptyList(), job.events("layoutLooked"), "a look that was stopped is not told as a look")
        assertTrue(
            job.events("providerCall").none { it.data?.str("kind") == "look" },
            "no look is told as a call that came back"
        )
    }

    @Test
    fun `a candidate stopped at the budget while a design that passed is still being looked at is told that another design had passed`() = testApplication {
        val looking = CompletableDeferred<Unit>()
        val script = LookScript(
            looks = { _, _ -> looking.complete(Unit); awaitCancellation() },
            layout = { _, input, _ -> if (candidateOf(input) == 1) goodAnswerFor(input) else awaitCancellation() }
        )
        val app = lookApp(dir, script.gemini, "on")
        // The budget is over when the look of layout 1 has begun, however long the judging before it took.
        app.layoutDesign.productionTimer = { due ->
            looking.await()
            due.noNewCalls.complete(Unit)
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertTrue(looking.isCompleted, "the look of layout 1 had begun before the budget ran out")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val design = job.events.single { it.type == "stageFinished" && it.stage == "design" }.data!!
        assertEquals("made", design.str("outcome"))
        assertEquals(1, design.getValue("index").jsonPrimitive.content.toInt())
        assertEquals("stopped", layoutFileOf(app, design.str("templateId")).provenance.look?.outcome)
        val stopped = job.events("candidateStopped").sortedBy { it.number("index") }
        assertEquals(listOf(2, 3), stopped.map { it.number("index") })

        for (e in stopped) {
            assertEquals("designReady", e.data!!.str("reason"))
            assertEquals("Layout ${e.number("index")} was stopped: the ${app.layoutDesign.designBudget.inWholeSeconds} s were over, and another design had passed the checks.", e.message)
        }
    }

    @Test
    fun `a look that is on its way when no new call may start is not stopped, and the design is saved with what it saw`() = testApplication {
        val looking = CompletableDeferred<Unit>()
        val budgetOver = CompletableDeferred<Unit>()
        val script = LookScript(
            looks = { _, _ ->
                looking.complete(Unit)
                budgetOver.await()
                modelReply(LOOK_NO_FAULTS)
            },
            layout = { _, input, _ -> if (candidateOf(input) == 1) goodAnswerFor(input) else awaitCancellation() }
        )
        val app = lookApp(dir, script.gemini, "on")
        // Only noNewCalls is complete while the look comes back: the calls on their way and the looks are stopped after
        // the design is saved.
        app.layoutDesign.productionTimer = { due ->
            looking.await()
            due.noNewCalls.complete(Unit)
            budgetOver.complete(Unit)
            due.firstSaved.await()
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, script.lookCalls.get())
        val design = job.events.single { it.type == "stageFinished" && it.stage == "design" }.data!!
        assertEquals("made", design.str("outcome"))
        assertEquals("clean", layoutFileOf(app, design.str("templateId")).provenance.look?.outcome)
        assertEquals(listOf("clean"), job.events("layoutLooked").map { it.data!!.str("outcome") })
        val stopped = job.events("candidateStopped").sortedBy { it.number("index") }
        assertEquals(listOf(2, 3), stopped.map { it.number("index") })
        assertEquals(setOf("designReady"), stopped.map { it.data!!.str("reason") }.toSet())
    }

    /**
     * A studio whose candidate 1 has its call on its way when the budget is over, with no design saved: the answer lands
     * after the budget, and [onLanding] runs just before it is returned. The timer is the real one ([dueByClock]) with
     * no budget left to wait for and a landing that only a saved design ends, so that the test waits for no clock.
     */
    private fun landingApp(onLanding: (StudioApp) -> Unit = {}): Pair<StudioApp, LookScript> {
        lateinit var app: StudioApp
        val captured = CompletableDeferred<DesignDue>()
        val asked = AtomicInteger()
        val allAsked = CompletableDeferred<Unit>()
        val script = LookScript(layout = { _, input, _ ->
            if (asked.incrementAndGet() == 3)
                allAsked.complete(Unit)

            if (candidateOf(input) == 1) {
                captured.await().noNewCalls.await()
                onLanding(app)
                goodAnswerFor(input)
            } else
                awaitCancellation()
        })
        app = lookApp(dir, script.gemini, "on")
        app.layoutDesign.productionTimer = { due ->
            captured.complete(due)
            allAsked.await()
            dueByClock(Duration.ZERO, 10.minutes, due)
        }

        return app to script
    }

    @Test
    fun `a call on its way when the budget is over, with no design saved, lands, passes and is saved with its look stopped, and its save ends the landing`() = testApplication {
        val (app, script) = landingApp()
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val design = job.events.single { it.type == "stageFinished" && it.stage == "design" }.data!!
        assertEquals("made", design.str("outcome"))
        assertEquals(1, design.getValue("index").jsonPrimitive.content.toInt())
        assertEquals("stopped", job.events("layoutSaved").single().data!!.str("look"))
        assertEquals("stopped", layoutFileOf(app, design.str("templateId")).provenance.look?.outcome)
        assertEquals(0, script.lookCalls.get(), "no look was sent after the budget")
        assertEquals(emptyList(), job.events("layoutLooked"), "a look that was stopped is not told as a look")
        val stopped = job.events("candidateStopped").sortedBy { it.number("index") }
        assertEquals(listOf(2, 3), stopped.map { it.number("index") }, "the save ended the landing: the calls on their way were abandoned")
        assertEquals(setOf("designReady"), stopped.map { it.data!!.str("reason") }.toSet())
    }

    @Test
    fun `no render is drawn for a look when no new call may start`() = testApplication {
        // The brand kit goes just before the answer lands: a render drawn after that fails and would be told as a look
        // that could not be made.
        val (app, script) = landingApp { it.brands.delete("migasol") }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        val saved = job.events("layoutSaved").single().data!!
        assertEquals("stopped", saved.str("look"))
        assertEquals(emptyList(), job.events("layoutLooked"))
        assertEquals(0, script.lookCalls.get())
    }

    // ---- how many calls ----

    @Test
    fun `one look call when it finds nothing, two calls when it names a fault, never a third, also when the repair is refused, fails or is rate limited`() {
        val clean = run(LookScript(), folder = "clean")
        assertEquals(listOf(1, 1), listOf(clean.script.lookCalls.get(), clean.script.layoutCalls.get()))
        val cases = mapOf<String, suspend (String) -> HttpReply>(
            "mended" to { input -> modelReply(mendedTall(input)) },
            "refused" to { _ -> okRecorded("not-json") },
            "failed" to { _ -> HttpReply(500, "{}") },
            "limited" to { _ -> HttpReply(429, "{}") }
        )
        for ((name, repair) in cases) {
            val r = run(naming(repair = repair), folder = name)
            assertEquals(JobStatus.SUCCEEDED, r.job.status, "$name: ${r.job.error}")
            assertEquals(1, r.script.lookCalls.get(), name)
            assertEquals(2 + if (name == "failed") 2 else 0, r.script.layoutCalls.get(), "$name: the first call and the repair, which the writer sends three times when the server fails")
            assertEquals(1, r.calls("look").size, name)
            assertEquals(1, r.calls("lookRepair").size, name)
        }
    }

    @Test
    fun `three candidates are asked at once and each is looked at once`() {
        val script = LookScript()
        val r = run(script, count = 3)
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(3, script.lookCalls.get())
        assertEquals(3, script.layoutCalls.get())
        assertTrue(script.gemini.mostInFlight <= 3, "in flight: ${script.gemini.mostInFlight}")
        assertEquals(listOf(1, 2, 3), r.looked.map { it.number("index") }.sorted())
    }

    @Test
    fun `a candidate accepted at its fourth call is looked at and mended with two more calls, six in all and no more`() {
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct")) },
            layout = { n, input, _ -> if (isRepairOfLook(input)) modelReply(mendedTall(input)) else if (n < 4) okRecorded("not-json") else goodAnswerFor(input) }
        )
        val r = run(script)
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(5, script.layoutCalls.get(), "four to get a design that passed, and the repair of the look")
        assertEquals(1, script.lookCalls.get())
        assertEquals(6, script.gemini.calls.get(), "MAX_ATTEMPTS and two")
        assertEquals(
            listOf(4 + 1, 4 + 2),
            listOf(r.calls("look").single().number("attempt"), r.calls("lookRepair").single().number("attempt"))
        )
        assertEquals(6, r.layoutFile().provenance.attempts, "the number of the call whose answer is the saved plan")
        assertTrue(r.answerPath(5).toFile().isFile && r.answerPath(6).toFile().isFile)
    }

    // ---- the mended layout ----

    @Test
    fun `a fault and a repair that passes every check and the guards, the mended plan is saved with its record, its events and its files, and the repair is told the studio's own sentence`() {
        val r = run(naming())
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        val made = r.layoutFile()
        assertEquals(3, made.provenance.attempts, "k + 2")
        assertEquals(
            listOf("mended", "overProduct", "tall"),
            listOf(
                made.provenance.look?.outcome,
                made.provenance.look?.faults?.single()?.fault,
                made.provenance.look?.faults?.single()?.shape
            )
        )
        assertEquals("gemini-4-hydrogen", made.provenance.look?.model)
        assertNull(made.provenance.look?.reason)
        val tilts = made.plan.getValue("layouts").jsonObject.mapValues { ((it.value.jsonObject["badge"] as? JsonObject)?.get("tilt") as? JsonPrimitive)?.content }
        assertEquals("-2", tilts["tall"], "the mended plan is the one saved")
        assertEquals("-4", tilts["portrait"])
        assertEquals("$OVER_PRODUCT_TALL It was asked for once more, and the mended layout passed every check.", r.looked.single().message)
        assertEquals("mended", r.looked.single().data!!.str("outcome"))
        assertEquals(
            listOf(buildJsonObject { put("fault", "overProduct"); put("shape", "tall"); put("size", "half-page") }),
            r.looked.single().data!!.getValue("faults").jsonArray.map { it.jsonObject }
        )
        assertEquals(3, r.saved.single().number("attempts"))
        assertEquals("mended", r.saved.single().data!!.str("look"))
        assertEquals("look", r.answer(2).kind)
        assertEquals("faults", r.answer(2).outcome)
        assertEquals("""{"faults":[{"picture":1,"fault":"overProduct"}]}""", r.answer(2).answer)
        assertEquals(listOf(TALL_OVER_PRODUCT_SENTENCE), r.answer(2).problems)
        val repair = r.answer(3)
        assertEquals(listOf("lookRepair", "accepted"), listOf(repair.kind, repair.outcome))
        assertEquals(PROMPT_VERSION, repair.promptVersion)
        assertTrue(TALL_OVER_PRODUCT_SENTENCE in repair.userPrompt)
        assertTrue("1. $TALL_OVER_PRODUCT_SENTENCE" in repair.userPrompt)
        assertTrue("\nMend only these faults, in the tall shape; write every other shape exactly as it is in your previous answer.\nReturn the whole corrected plan as JSON only." in repair.userPrompt)
        assertTrue("It passed every check, and was then looked at as finished pictures; these faults were seen:\n1. " in repair.userPrompt)
        assertTrue("\n\nYour previous answer:\n{" in repair.userPrompt)
        // The repair is an ordinary layout call that carries the studio's own drawing of the one shape the look named
        // (the look's own request carries three), then the photographs that went with the first request.
        val sent = r.script.gemini.pictures.map { it.size }
        assertEquals(3, sent.size)
        assertEquals(listOf(sent[0], 3, 1 + sent[0]), sent, "request, look, repair")
        assertTrue(sent[0] < 3)
        assertEquals(listOf("render 1: Half-page 300x600"), repair.pictures.take(1))
        assertTrue(
            "It passed every check, and was then looked at as finished pictures; these faults were seen:\n1. $TALL_OVER_PRODUCT_SENTENCE\nThe first picture sent with this request is your previous answer as the studio drew it: it is the tall shape at Half-page 300x600. Gray boxes stand in for the logo and for words this request does not send; they are not faults. The pictures after it are the campaign's photographs, as in the first request. Look at the drawing before you mend: it shows the faults named above.\n" in repair.userPrompt,
            repair.userPrompt
        )
        assertEquals(listOf("lookRepair"), r.calls("lookRepair").map { it.data!!.str("kind") })
    }

    @Test
    fun `the providerCall events of the look and of the repair are told by the fields of the event, with index 0 and the layout's number`() {
        val usage = buildJsonObject { put("total_input_tokens", 3100); put("total_output_tokens", 20); put("total_thought_tokens", 400); put("total_tokens", 3520) }
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct"), usage = usage) },
            layout = { _, input, _ -> if (isRepairOfLook(input)) modelReply(mendedTall(input)) else goodAnswerFor(input) }
        )
        val r = run(script)
        val look = r.calls("look").single().data!!
        assertEquals(
            setOf(
                "provider",
                "model",
                "purpose",
                "index",
                "attempt",
                "ms",
                "ok",
                "kind",
                "pictures",
                "layout",
                "thinkingLevel",
                "replyStatus",
                "inputTokens",
                "outputTokens",
                "thoughtTokens",
                "totalTokens"
            ),
            look.keys
        )
        assertEquals(
            listOf("gemini", "layout", "look", "low", "completed"),
            listOf("provider", "purpose", "kind", "thinkingLevel", "replyStatus").map { look.str(it) }
        )
        assertEquals(
            listOf(0, 1, 2, 3),
            listOf("index", "layout", "attempt", "pictures").map { look.getValue(it).jsonPrimitive.content.toInt() }
        )
        assertEquals(
            listOf(3100, 20, 400, 3520),
            listOf("inputTokens", "outputTokens", "thoughtTokens", "totalTokens").map { look
                .getValue(it)
                .jsonPrimitive.content
                .toInt() }
        )
        assertEquals("true", look.getValue("ok").jsonPrimitive.content)
        assertTrue(
            Regex("Gemini looked at layout 1 in \\d+\\.\\d s\\.").matches(r.calls("look").single().message),
            r.calls("look").single().message
        )
        val repair = r.calls("lookRepair").single().data!!
        assertEquals(listOf("lookRepair", "layout"), listOf(repair.str("kind"), repair.str("purpose")))
        assertEquals(
            listOf(0, 1, 3),
            listOf("index", "layout", "attempt").map { repair.getValue(it).jsonPrimitive.content.toInt() }
        )
        assertTrue(Regex("Gemini returned a layout in \\d+\\.\\d s\\.").matches(r.calls("lookRepair").single().message))
        // No slot of any page counts a call with index 0 against a candidate; an ordinary call names its candidate.
        assertEquals(
            listOf(1),
            r.job.events("providerCall").filter { it.data?.str("kind") == "compose" }.map { it.number("index") },
            "an ordinary call names its candidate"
        )
        assertTrue(
            r.job.events("providerCall").filter { it.data?.str("kind") != "compose" }.all { it.number("index") == 0 }
        )
    }

    // ---- what is kept ----

    private fun keptCase(
        name: String,
        repair: suspend (String) -> HttpReply,
        reason: String,
        tail: String,
        calls: Int = 2
    ) {
        val r = run(naming(repair = repair), folder = name)
        assertEquals(JobStatus.SUCCEEDED, r.job.status, "$name: ${r.job.error}")
        val made = r.layoutFile()
        assertEquals(passedPlan(), made.plan, "$name: the saved plan is the plan that passed, byte for byte")
        assertEquals(1, made.provenance.attempts, name)
        assertEquals(listOf("kept", reason), listOf(made.provenance.look?.outcome, made.provenance.look?.reason), name)
        assertEquals(listOf("overProduct"), made.provenance.look?.faults?.map { it.fault }, name)
        assertEquals("$OVER_PRODUCT_TALL $tail", r.looked.single().message, name)
        assertEquals(reason, r.looked.single().data!!.str("reason"), name)
        assertEquals("kept", r.looked.single().data!!.str("outcome"), name)
        assertEquals(calls, r.script.layoutCalls.get(), "$name: calls of the writer")
        assertEquals(1, r.script.lookCalls.get(), name)
    }

    @Test
    fun `a repair that fails the gate keeps the plan that passed`() = keptCase(
        "refused", { _ -> okRecorded("not-json") }, "refused", "It was asked for once more, but the mended layout did not pass the checks, so the layout stays as it passed them."
    )

    @Test
    fun `a repair that fails three times keeps the plan that passed`() = keptCase(
        "failed",
        { _ -> HttpReply(500, "{}") },
        "failed",
        "It was asked for once more, but no mended layout came back, $KEPT_AS_PASSED",
        calls = 4
    )

    @Test
    fun `a repair that is answered 429 keeps the plan that passed and nothing is sent after it`() {
        keptCase(
            "limited",
            { _ -> HttpReply(429, "{}") },
            "limited",
            "Gemini is limiting requests, so it was not asked for again; the layout stays as it passed the checks."
        )
    }

    @Test
    fun `a repair that returns the same plan keeps the plan that passed`() = keptCase(
        "same",
        { input -> modelReply(passing(input)) },
        "same",
        "It was asked for once more, but the answer was the same layout, $KEPT_AS_PASSED"
    )

    @Test
    fun `a repair that also changes a shape that was not named keeps the plan that passed`() = keptCase(
        "changedOthers", { input -> modelReply(mendedEverywhere(input)) }, "changedOthers",
        "It was asked for once more, but the answer also changed sizes that were not named, $KEPT_AS_PASSED"
    )

    @Test
    fun `a repair that leaves out more of the words keeps the plan that passed`() = keptCase(
        "worse",
        { input -> modelReply(mendedWorse(input)) },
        "worse",
        "It was asked for once more, but the mended layout leaves out or squeezes more, $KEPT_AS_PASSED"
    )

    /**
     * The arch plan with the banner devices of the calm-round system plan: a design with more to it than the arch plan
     * alone, in the wide and strip sizes that are bare without them.
     */
    private fun withBanners(plan: String): String {
        val banners = studioJson.parseToJsonElement(Files.readString(Path.of(CALM_ROUND))).jsonObject.getValue("banners")

        return JsonObject(studioJson.parseToJsonElement(plan).jsonObject + ("banners" to banners)).toString()
    }

    @Test
    fun `a repair that takes the banner devices away has less to it, and the plan that passed is kept`() {
        val withDevices = LookScript(layout = { _, input, _ -> modelReply(withBanners(passing(input))) })
        val passed = run(withDevices, mode = "off", folder = "poorer-base").layoutFile().plan
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct", 1)) },
            layout = { _, input, _ ->
                modelReply(if (isRepairOfLook(input)) mendedTall(input) else withBanners(passing(input)))
            }
        )

        val r = run(script, folder = "poorer")
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        val made = r.layoutFile()
        assertEquals(passed, made.plan, "the saved plan is the plan that passed, byte for byte")
        assertEquals(1, made.provenance.attempts)
        assertEquals(listOf("kept", "poorer"), listOf(made.provenance.look?.outcome, made.provenance.look?.reason))
        assertEquals("poorer", r.looked.single().data!!.str("reason"))
        assertEquals("$OVER_PRODUCT_TALL It was asked for once more, but the mended layout has less to it than the one that passed, $KEPT_AS_PASSED", r.looked.single().message)
        assertEquals(2, r.script.layoutCalls.get())
        assertEquals(
            listOf("lookRepair", "poorer", listOf("The mended layout has less to it than the one that passed.")),
            r.answer(3).let { listOf(it.kind, it.outcome, it.problems) }
        )
    }

    @Test
    fun `each guard writes its sentence and outcome in the answer file of the repair`() {
        val cases = listOf(
            Triple(
                "same",
                "The mended layout was the same as the one that passed.",
                { input: String -> passing(input) }
            ),
            Triple(
                "changedOthers",
                "The mended layout changed shapes that were not named: portrait, square and landscape.",
                { input: String -> mendedEverywhere(input) }
            ),
            Triple(
                "worse",
                "The mended layout leaves out or squeezes more than the one that passed.",
                { input: String -> mendedWorse(input) }
            )
        )

        for ((name, sentence, plan) in cases) {
            val r = run(naming(repair = { input -> modelReply(plan(input)) }), folder = name)
            val file = r.answer(3)
            assertEquals(
                listOf("lookRepair", name, listOf(sentence)),
                listOf(file.kind, file.outcome, file.problems),
                name
            )
        }
    }

    @Test
    fun `a look that cannot be used leaves the design as it passed, an answer that is not JSON and a look that fails three times`() {
        val plan = passedPlan()
        val notJson = run(LookScript(looks = { _, _ -> modelReply("There is a fault, I think.") }), folder = "notjson")
        assertEquals(plan, notJson.layoutFile().plan)
        assertEquals(
            listOf("notLooked", "unusable"),
            listOf(notJson.layoutFile().provenance.look?.outcome, notJson.layoutFile().provenance.look?.reason)
        )
        assertEquals("Layout 1 could not be looked at, so it stays as it passed the checks. The answer was not JSON.", notJson.looked.single().message)
        assertEquals(1, notJson.script.layoutCalls.get())
        assertEquals("unusable", notJson.answer(2).outcome)
        assertEquals("", notJson.answer(2).answer)

        val failing = LookScript(looks = { _, _ -> HttpReply(500, """{"error":{"message":"inside"}}""") })
        val failed = run(failing, folder = "failed")
        assertEquals(plan, failed.layoutFile().plan)
        assertEquals(3, failing.lookCalls.get(), "a server error is sent three times")
        assertEquals(
            listOf("notLooked", "failed"),
            listOf(failed.layoutFile().provenance.look?.outcome, failed.layoutFile().provenance.look?.reason)
        )
        assertEquals("Layout 1 could not be looked at, so it stays as it passed the checks. Gemini returned HTTP 500.", failed.looked.single().message)
        assertEquals("false", failed.calls("look").single().data!!.getValue("ok").jsonPrimitive.content)
        assertTrue(
            Regex("Gemini did not look at layout 1 after \\d+\\.\\d s: Gemini returned HTTP 500").matches(
                failed.calls("look").single().message
            ),
            failed.calls("look").single().message
        )
        assertEquals(1, failed.script.layoutCalls.get())
    }

    @Test
    fun `a looker that throws an unexpected exception leaves the design as it passed, with one layoutLooked that says so, no repair, and nothing of the exception's message in any event, file or log line`() {
        val data = Base64.getEncoder().encodeToString(ByteArray(300) { (it * 31 + 7).toByte() })
        val message = "the look stopped with the key $FAKE_KEY and the data $data"
        val plan = passedPlan()
        val looker = ThrowingLooker(message)
        val logs = LogCapture()
        val control = "log capture control"

        val r = try {
            serverLog.error(control)
            runWith(looker)
        } finally {
            logs.detach()
        }

        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(1, looker.looks.get(), "the looker was asked once")
        val made = r.layoutFile()
        assertEquals(plan, made.plan, "the saved plan is the plan the same job saves with no look")
        assertEquals(1, made.provenance.attempts)
        assertEquals(LayoutLookRecord("notLooked", reason = "error"), made.provenance.look)
        assertEquals(1, r.saved.size)
        assertEquals("notLooked", r.saved.single().data!!.str("look"))
        assertEquals(1, r.saved.single().number("attempts"))
        val one = r.looked.single()
        assertEquals("Layout 1 could not be looked at, so it stays as it passed the checks. The look stopped on an unexpected error.", one.message)
        val fields = one.data!!
        assertEquals(listOf("notLooked", "error"), listOf(fields.str("outcome"), fields.str("reason")))
        assertEquals(JsonArray(emptyList()), fields.getValue("faults"))
        assertTrue(
            r.job.events.indexOf(one) < r.job.events.indexOf(r.saved.single()),
            "layoutLooked comes before layoutSaved"
        )
        assertEquals(emptyList(), r.calls("lookRepair"), "no repair is asked for")
        assertEquals(emptyList(), r.calls("look"), "the look did not answer, so there is no call to report")
        assertEquals(1, r.script.layoutCalls.get(), "no layout is asked for after the design that passed")
        assertEquals(0, r.script.lookCalls.get())
        assertFalse(Files.exists(r.answerPath(2)), "no answer file of a look that gave none")

        // Nothing the exception said is anywhere: not in the events and the job, not in a file of the workspace, not in
        // a log line. The log line that is there names the class only.
        val kept = r.files() + ("the job" to studioJson.encodeToString(Job.serializer(), r.job))
        val names = kept.map { it.first.replace('\\', '/') }
        assertTrue(names.any { it.contains("/jobs/") } && names.any { it.contains("/layouts/answers/") } && names.any { it.endsWith("/layouts/${made.id}.json") }, "positive control: the job, the layout and its answer are searched: $names")
        val forbidden = listOf(message, FAKE_KEY, data, data.take(64), data.take(200))

        for ((name, text) in kept)
            for (piece in forbidden)
                assertFalse(piece in text, "$name holds ${piece.take(40)}")

        val lines = logs.lines
        assertTrue(control in lines.first(), "positive control: the capture saw the line the test wrote: $lines")
        val own = lines.filter { "The look of a layout stopped" in it }
        assertEquals(1, own.size, "positive control: the capture saw the studio's own line: $lines")
        assertTrue("unexpected java.lang.IllegalStateException." in own.single(), own.single())

        for (line in lines)
            for (piece in forbidden)
                assertFalse(piece in line, "a log line holds ${piece.take(40)}: ${line.take(120)}")
    }

    @Test
    fun `in record mode a named fault is recorded and nothing is asked for again`() {
        val r = run(naming(), mode = "record")
        assertEquals(JobStatus.SUCCEEDED, r.job.status, r.job.error)
        assertEquals(1, r.script.layoutCalls.get(), "no repair is sent")
        assertEquals(1, r.script.lookCalls.get())
        assertEquals(passedPlan(), r.layoutFile().plan)
        assertEquals("recorded", r.layoutFile().provenance.look?.outcome)
        assertEquals(listOf("overProduct"), r.layoutFile().provenance.look?.faults?.map { it.fault })
        assertEquals(1, r.layoutFile().provenance.attempts)
        assertEquals("$OVER_PRODUCT_TALL The studio only records what the look sees, so the layout stays as it passed the checks.", r.looked.single().message)
        assertEquals(emptyList(), r.calls("lookRepair"))
    }

    // ---- cancellation ----

    private fun cancelled(r: Run, script: LookScript, calls: Int) {
        assertEquals(JobStatus.CANCELLED, r.job.status, r.job.error)
        assertEquals(emptyList(), r.looked, "no layoutLooked is emitted for a look that was stopped")
        assertEquals(1, r.saved.size, "the plan that passed is saved and reported")
        assertEquals("stopped", r.saved.single().data!!.str("look"))
        assertEquals("stopped", r.layoutFile().provenance.look?.outcome)
        assertEquals(false, r.saved.single().data!!.getValue("richnessMeasured").jsonPrimitive.boolean, "the plan is saved unmeasured")
        assertEquals(0L, r.saved.single().data!!.getValue("richnessMs").jsonPrimitive.long, "and was not scored")
        assertEquals(passedPlan(), r.layoutFile().plan, "as it passed")
        assertEquals(1, r.layoutFile().provenance.attempts)
        assertEquals(calls, script.layoutCalls.get())
        assertEquals(1, script.lookCalls.get())
    }

    private fun cancelling(script: LookScript, started: CompletableDeferred<Unit>, folder: String): Run {
        val app = lookApp(dir.resolve(folder), script.gemini, "on", folder = "w")
        lateinit var job: Job
        testApplication {
            application { studioModule(app) }
            val id = client.startLayouts(GOLDEN, "{\"count\":1}")
            withTimeout(240.seconds) { started.await() }
            app.jobRunner.cancel(id)
            job = app.awaitJob(id)
        }
        return Run(app, job, script)
    }

    @Test
    fun `a job cancelled while the look waits saves the plan that passed, sends no repair, and ends cancelled`() {
        val started = CompletableDeferred<Unit>()
        val script = LookScript(looks = { _, _ -> started.complete(Unit); awaitCancellation() })
        cancelled(cancelling(script, started, "look-waits"), script, calls = 1)
    }

    @Test
    fun `a job cancelled while the repair waits saves the plan that passed and ends cancelled`() {
        val started = CompletableDeferred<Unit>()
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct")) },
            layout = { _, input, _ -> if (isRepairOfLook(input)) { started.complete(Unit); awaitCancellation() } else goodAnswerFor(input) }
        )
        cancelled(cancelling(script, started, "repair-waits"), script, calls = 2)
    }

    /**
     * The permits every proof of the studio takes, two at once; a test that holds them all keeps a proof that is asked
     * for from beginning.
     */
    private fun proofPermits(app: StudioApp): Semaphore =
        LayoutLibrary::class.java.getDeclaredField("proofs").let { field ->
            field.isAccessible = true
            field.get(app.layoutLibrary) as Semaphore
        }

    @Test
    fun `a job cancelled during the proof of the mended layout saves the plan that passed and ends cancelled`() {
        lateinit var studio: StudioApp
        var held = 0
        // The repair is answered with a mended plan, but every permit of the proofs is held first: the job emits the
        // stageStarted "prove" of the mended plan and waits inside prove until the cancel.
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct")) },
            layout = { _, input, _ ->
                if (isRepairOfLook(input)) {
                    val permits = proofPermits(studio)

                    while (permits.tryAcquire())
                        held++

                    modelReply(mendedTall(input))
                } else
                    goodAnswerFor(input)
            }
        )
        val app = lookApp(dir.resolve("repair-proof"), script.gemini, "on", folder = "w")
        studio = app
        lateinit var job: Job

        try {
            testApplication {
                application { studioModule(app) }
                val id = client.startLayouts(GOLDEN, "{\"count\":1}")
                // The cancel is sent when the second proof of layout 1 has been announced: no sooner, and the job
                // cannot go past it.
                withTimeout(240.seconds) {
                    while ((app.jobRunner.find(id)?.events("stageStarted")?.count { it.stage == "prove" && it.number("index") == 1 } ?: 0) < 2)
                        delay(10.milliseconds)
                }
                app.jobRunner.cancel(id)
                job = app.awaitJob(id)
            }
        } finally {
            repeat(held) { proofPermits(app).release() }
        }

        val r = Run(app, job, script)
        assertTrue(held > 0, "the proof's permits were held")
        cancelled(r, script, calls = 2)
        val proving = job.events.filter { it.type == "stageStarted" && it.stage == "prove" && it.number("index") == 1 }
        assertEquals(2, proving.size, "the proof of the plan that passed, and the proof of the mended plan")
        val events = job.events
        assertTrue(
            events.indexOf(r.calls("lookRepair").single()) < events.indexOf(proving[1]),
            "the repair answered before the mended plan was proved"
        )
        assertTrue(
            events.indexOf(proving[1]) < events.indexOf(job.events("cancelled").single()),
            "the second proof began before the stop"
        )
        assertFalse(Files.exists(r.answerPath(3)), "the mended plan was never judged: the job stopped inside its proof")
    }

    // ---- a render that fails ----

    @Test
    fun `a render that throws is not looked at, one fewer call, and the design is saved as it passed`() {
        lateinit var app: StudioApp
        val script = LookScript(layout = { _, input, _ ->
            // The brand kit goes after the photographs were read and before the renders are drawn: the renders cannot
            // be made.
            app.brands.delete("migasol")
            goodAnswerFor(input)
        })
        val studio = lookApp(dir, script.gemini, "on", folder = "w")
        app = studio
        lateinit var job: Job
        testApplication {
            application { studioModule(studio) }
            job = studio.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        }
        val r = Run(studio, job, script)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(0, script.lookCalls.get(), "no request for the look")
        assertEquals(1, script.layoutCalls.get())
        assertEquals(
            listOf("notLooked", "render"),
            listOf(r.layoutFile().provenance.look?.outcome, r.layoutFile().provenance.look?.reason)
        )
        assertEquals("Layout 1 could not be looked at, so it stays as it passed the checks. The sizes could not be drawn.", r.looked.single().message)
        assertEquals(emptyList(), r.calls("look"))
        assertEquals(1, r.saved.size)
    }
}
