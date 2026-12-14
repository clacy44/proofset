package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.generate.gemini.geminiDesignLooker
import io.github.clacy44.creative.pipeline.generate.gemini.geminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiTranslator
import io.github.clacy44.creative.pipeline.generate.openai.openAiDesignLooker
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.listProviderModels
import io.github.clacy44.creative.studio.keys.probeProviderKey
import io.github.clacy44.creative.studio.production.seedProduction
import io.github.clacy44.creative.studio.workspace.S3_BUCKET_SETTING
import io.github.clacy44.creative.studio.workspace.S3_PREFIX_SETTING
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import io.github.clacy44.creative.studio.workspace.seed.finishExamplesInBackground
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.Path
import kotlinx.coroutines.runBlocking

/**
 * The studio's wiring for [config], ready to serve. Provider keys come from [envFile] and the environment; they stay
 * inside StudioApp, and a key saved or removed while the studio runs is written to [envFile] (the environment's own
 * keys are read-only). With [localOnly] the studio keeps its workspace in the plain folder even when the settings name a
 * bucket (see [settingsFor]). First start: seeds the workspace from the examples folder, and starts the step that finishes
 * the example campaigns in the background. A folder that is not a finished workspace makes this throw [SeedException], and
 * the caller words it for the person.
 */
fun openStudio(config: StudioConfig, envFile: Path, localOnly: Boolean = false): StudioApp {
    val keys = KeyStore(KeyFile(envFile), System.getenv(), ::probeProviderKey, ::listProviderModels)
    val app = StudioApp(
        config = config,
        settings = settingsFor(keys.start, localOnly),
        subjectLocatorFactory = ::geminiSubjectLocator,
        designLookerFactory = ::geminiDesignLooker,
        translatorFactory = ::geminiTranslator,
        openAiDesignLookerFactory = ::openAiDesignLooker,
        keyStore = keys
    )

    runBlocking { seedIfNeeded(app) { campaigns -> seedProduction(app, campaigns) } }
    finishExamplesInBackground(app)

    return app
}

/**
 * The settings that StudioApp is handed: [start] as it is, or with [S3_BUCKET_SETTING] and [S3_PREFIX_SETTING] left out
 * when [localOnly], so the workspace is the plain folder and no AWS client is made. Every other setting stays. These two
 * are read only when the workspace is opened; the key store never brings them back, as it only changes provider keys.
 */
internal fun settingsFor(start: Map<String, String>, localOnly: Boolean): Map<String, String> =
    if (localOnly) start - S3_BUCKET_SETTING - S3_PREFIX_SETTING else start
