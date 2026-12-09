package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.generate.gemini.geminiDesignLooker
import io.github.clacy44.creative.pipeline.generate.gemini.geminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiTranslator
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.probeProviderKey
import io.github.clacy44.creative.studio.production.seedProduction
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.Path
import kotlinx.coroutines.runBlocking

/**
 * The studio's wiring for [config], ready to serve. Provider keys come from [envFile] and the environment; they stay
 * inside StudioApp, and a key saved or removed while the studio runs is written to [envFile] (the environment's own
 * keys are read-only). First start: seeds the workspace from the examples folder (F.5). A folder that is not a finished
 * workspace makes this throw [SeedException], and the caller words it for the person.
 */
fun openStudio(config: StudioConfig, envFile: Path): StudioApp {
    val keys = KeyStore(KeyFile(envFile), System.getenv(), ::probeProviderKey)
    val app = StudioApp(
        config = config,
        settings = keys.start,
        subjectLocatorFactory = ::geminiSubjectLocator,
        designLookerFactory = ::geminiDesignLooker,
        translatorFactory = ::geminiTranslator,
        keyStore = keys
    )

    runBlocking { seedIfNeeded(app) { campaigns -> seedProduction(app, campaigns) } }

    return app
}
