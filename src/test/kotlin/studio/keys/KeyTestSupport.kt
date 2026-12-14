package io.github.clacy44.creative.studio.keys

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.ModelListing
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.TEST_KEY
import io.github.clacy44.creative.pipeline.generate.gemini.probeGeminiKey
import io.github.clacy44.creative.pipeline.generate.openai.probeOpenAiKey
import io.github.clacy44.creative.pipeline.generate.photoroom.probePhotoroomKey
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import io.github.clacy44.creative.pipeline.translate.TranslationResult
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.delivery.WebhookCall
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.stubTokens
import io.github.clacy44.creative.studio.testCatalog
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.openWorkspace
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory

/** Two fake keys with no shape of any provider's: only knowing the value can remove one from a text. */
const val KEY_ONE = "test-key-one-test-key-one"
const val KEY_TWO = "test-key-two-test-key-two"

/** The pieces of [key] of [size] characters: a text that holds one of them quotes part of the key. */
fun piecesOf(key: String, size: Int = 8): List<String> = (0..key.length - size).map { key.substring(it, it + size) }

/** Fails when [text] holds any piece of eight characters of any of [keys]; [where] says what was searched. */
fun assertNoPiece(text: String, where: String, vararg keys: String) {
    for (key in keys)
        for (piece in piecesOf(key))
            assertFalse(text.contains(piece), "$where holds a piece of a key")
}

/**
 * Every line the "studio" logger and the root logger take while it is attached, with the text of its throwable and of
 * the causes of that: what a log file would hold.
 */
class CapturedLogs {
    private val appender = ListAppender<ILoggingEvent>().also { it.start() }
    private val loggers = listOf("studio", Logger.ROOT_LOGGER_NAME).map { LoggerFactory.getLogger(it) as Logger }

    init {
        loggers.forEach { it.addAppender(appender) }
    }

    private fun textOf(throwable: IThrowableProxy?): String = if (throwable == null) "" else throwable.className + ": " + throwable.message + "\n" + textOf(throwable.cause)

    /** Every captured line, with its arguments and its throwable. */
    val text: String get() = appender.list.toList().joinToString("\n") { it.formattedMessage + " " + it.argumentArray.orEmpty().joinToString(" ") + " " + textOf(it.throwableProxy) }

    /** The formatted message of every captured line. */
    val messages: List<String> get() = appender.list.toList().map { it.formattedMessage }

    /** Stops capturing. */
    fun detach() {
        loggers.forEach { it.detachAppender(appender) }
        appender.stop()
    }
}

/**
 * The key every factory of a [KeyedStudio] was given, in the order they were built: what each provider object was made
 * with.
 */
class KeyRecorder {
    val generators = CopyOnWriteArrayList<String?>()
    val writers = CopyOnWriteArrayList<String>()
    val locators = CopyOnWriteArrayList<String>()
    val lookers = CopyOnWriteArrayList<String>()
    val translators = CopyOnWriteArrayList<String>()

    /** How many provider objects of every kind were built. */
    val built: Int get() = generators.size + writers.size + locators.size + lookers.size + translators.size

    /** Every key any factory was given. */
    fun all(): List<String> = (generators.filterNotNull() + writers + locators + lookers + translators)
}

/** A layout writer that makes no request: it answers with nothing. */
class FakeWriter(override val model: String) : LayoutWriter {
    override val id = "gemini"
    override suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String?,
        schema: AnswerSchema
    ): LayoutReply = LayoutNone(schemaDropped = false)
}

private class FakeLocator(override val model: String) : SubjectLocator {
    override val id = "gemini"
    override suspend fun locate(photograph: ByteArray, name: String, description: String): SubjectLocation = SubjectNotFound()
}

private class FakeLooker(override val model: String) : DesignLooker {
    override val id = "gemini"
    override val thinkingLevel = "low"
    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult = LookClean()
}

private class FakeTranslator(override val model: String) : Translator {
    override val id = "gemini"
    override suspend fun translate(request: TranslationRequest): TranslationResult = error(
        "a key test never asks a translator"
    )
}

/** The reply of a model listing that accepts the key. */
fun listingFor(): KeyReply = KeyReply(200, listed = true)

/** The made-up models a studio's default lister lists: both generate content; the first says it can think, the second says nothing of it. */
val FAKE_MODELS = listOf(
    ListedModel("model-test-b", listOf("generateContent"), thinking = true),
    ListedModel("model-test-a", listOf("generateContent"))
)

/** What the real probe of [key] makes of [reply], told by a server of this machine. */
fun probeOf(key: ProviderKey, reply: HttpReply): KeyReply = runBlocking(Dispatchers.IO) {
    // Its own scope, so that a test that runs on virtual time still waits for the server of this machine.
    val provider = FakeProvider.replying(reply)

    when (key) {
        ProviderKey.GEMINI -> probeGeminiKey(TEST_KEY, provider.baseUrl)
        ProviderKey.OPENAI -> probeOpenAiKey(TEST_KEY, provider.baseUrl + "/v1")
        ProviderKey.PHOTOROOM -> probePhotoroomKey(TEST_KEY, provider.baseUrl + "/v2/account")
    }
}

/**
 * A studio over a key store on its own settings file, whose provider factories never build a real client: each records
 * the key it was given in [recorder] and returns a fake. probe is the store's scripted check, and [probed] holds
 * every (provider, key) it was asked about; [lister] is its scripted listing of models (a few made-up names by default,
 * and none when null), and [KeyedStudio.listed] holds every (provider, key) it was asked to list. Nothing here reaches a
 * provider.
 */
class KeyedStudio(
    val app: StudioApp,
    val store: KeyStore,
    val settingsFile: Path,
    val recorder: KeyRecorder,
    val probed: CopyOnWriteArrayList<Pair<ProviderKey, String>>,
    val listed: CopyOnWriteArrayList<Pair<ProviderKey, String>> = CopyOnWriteArrayList()
)

/** [text] written as the settings file at [path] (its folder made), and [path]. */
fun settingsFileWith(path: Path, text: String): Path {
    Files.createDirectories(path.parent)
    Files.write(path, text.toByteArray(Charsets.UTF_8))
    return path
}

/**
 * A studio on [dir]'s "workspace" with a key store over [settingsFile] (by default dir/settings/.env, which may not
 * exist) and [environment]. [probe] answers every check (the default accepts the key). The stub catalog and tokens
 * are used unless [renderer] is true; [examples] is the folder the first start seeds from. [generator] makes the image
 * generator from the provider and the key it was given; [writer] makes the layout writer; [move] replaces the move that
 * puts a written settings file in place; [webhookCall] is the studio's call to the delivery webhook.
 */
fun keyedStudio(
    dir: Path,
    environment: Map<String, String> = emptyMap(),
    settingsFile: Path = dir.resolve("settings").resolve(".env"),
    probe: (suspend (ProviderKey, String) -> KeyReply)? = { _, _ -> listingFor() },
    renderer: Boolean = false,
    examples: Path = examplesFolder,
    workspace: Workspace? = null,
    move: ((Path, Path) -> Unit)? = null,
    generator: (GeneratorName, String?) -> ImageGenerator = { name, _ -> FakeGenerator(id = name.flag) },
    writer: (key: String, model: String, thinking: String) -> LayoutWriter = { _, model, _ -> FakeWriter(model) },
    webhookCall: WebhookCall = WebhookCall(),
    lister: ModelLister? = { _, _ -> ModelListing(listingFor(), FAKE_MODELS) }
): KeyedStudio {
    val recorder = KeyRecorder()
    val probed = CopyOnWriteArrayList<Pair<ProviderKey, String>>()
    val file = if (move == null) KeyFile(settingsFile) else KeyFile(settingsFile, move)
    val scripted: KeyProbe? = probe?.let { answer -> { key, value -> probed += key to value; answer(key, value) } }
    val listed = CopyOnWriteArrayList<Pair<ProviderKey, String>>()
    val scriptedLister: ModelLister? = lister?.let { answer -> { key, value -> listed += key to value; answer(key, value) } }
    val store = KeyStore(file, environment, scripted, scriptedLister)
    val config = StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examples)
    val generatorFactory: (GeneratorName?, Map<String, String>) -> ImageGenerator = { name, settings ->
        val chosen = name ?: GeneratorName.PLACEHOLDER
        val key = ProviderKey.entries.firstOrNull { it.id == chosen.flag }?.let { settings[it.setting] }
        recorder.generators += key
        generator(chosen, key)
    }
    val writerFactory: (String, String, String) -> LayoutWriter = { key, model, thinking ->
        recorder.writers += key
        writer(key, model, thinking)
    }
    val locatorFactory: (String, String, (String) -> Boolean) -> SubjectLocator = { key, model, _ ->
        recorder.locators += key
        FakeLocator(model)
    }
    val lookerFactory: (String, String) -> DesignLooker = { key, model ->
        recorder.lookers += key
        FakeLooker(model)
    }
    val translatorFactory: (String, String) -> Translator = { key, model ->
        recorder.translators += key
        FakeTranslator(model)
    }
    val opened = workspace ?: openWorkspace(config.workspace, store.start)

    val app = if (renderer) {
        StudioApp(
            config,
            store.start,
            workspace = opened,
            generatorFactory = generatorFactory,
            layoutWriterFactory = writerFactory,
            subjectLocatorFactory = locatorFactory,
            designLookerFactory = lookerFactory,
            translatorFactory = translatorFactory,
            keyStore = store,
            webhookCall = webhookCall
        )
    } else {
        StudioApp(
            config,
            store.start,
            workspace = opened,
            catalog = testCatalog,
            tokensFor = ::stubTokens,
            generatorFactory = generatorFactory,
            layoutWriterFactory = writerFactory,
            subjectLocatorFactory = locatorFactory,
            designLookerFactory = lookerFactory,
            translatorFactory = translatorFactory,
            keyStore = store,
            webhookCall = webhookCall
        )
    }

    return KeyedStudio(app, store, settingsFile, recorder, probed, listed)
}
