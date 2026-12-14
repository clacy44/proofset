package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.generate.silenceSdkLogs
import io.github.clacy44.creative.pipeline.render.text.useJniFontLayout
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import java.nio.file.Path
import kotlin.system.exitProcess

/** The port the development server listens on when none is given. */
const val DEFAULT_PORT = 7070

/** The system property the installed start script sets to the repository's examples folder. */
private const val EXAMPLES_PROPERTY = "dev.examples"

/** The system property the installed start script sets to the repository's built pages. */
private const val WEB_PROPERTY = "dev.web"

private val usage = """
    Usage: dev-server [--workspace <folder>] [--port <number>] [--web <folder>] [--examples <folder>] [--local]

      --workspace  where campaigns, brands and assets are kept (default: workspace)
      --port       the port to listen on, on 127.0.0.1 only (default: $DEFAULT_PORT)
      --web        the built front end to serve (default: none, the API only)
      --examples   the folder the first start is seeded from (default: examples)
      --local      keep the workspace in the folder even when the settings name an S3_BUCKET (no AWS is used)

    The installed script (build/dev/bin/dev-server) defaults --examples and --web to the repository's examples and studio-web/dist
    folders, so it starts from any working directory. The workspace and the .env file stay relative to the working directory.
""".trimIndent()

/** A mistake in the arguments, worded for the person who typed them. */
class StudioUsageException(message: String) : Exception(message)

/**
 * Reads `--flag value`, `--flag=value` and the switch `--local`. A flag that is absent falls back to [defaultExamples] and [defaultWeb].
 * Throws [StudioUsageException] for an unknown flag, a missing value or a bad port.
 */
fun parseStudioArgs(
    args: Array<String>,
    defaultExamples: Path = Path.of("examples"),
    defaultWeb: Path? = null
): StudioConfig {
    val values = mutableMapOf<String, String>()
    var localOnly = false
    var i = 0

    while (i < args.size) {
        if (args[i] == "--local") {
            localOnly = true
            i++
            continue
        }

        val flag = args[i].substringBefore("=")

        if (flag !in setOf("--workspace", "--port", "--web", "--examples"))
            throw StudioUsageException("unknown option \"${args[i]}\"")

        val value = if ("=" in args[i]) args[i].substringAfter("=") else args.getOrNull(++i)
        values[flag] = value ?: throw StudioUsageException("$flag needs a value")
        i++
    }

    val port = values["--port"]?.let { it.toIntOrNull()?.takeIf { p -> p in 1..65535 } ?: throw StudioUsageException("--port must be 1 to 65535, but is \"$it\"") }

    return StudioConfig(
        workspace = Path.of(values["--workspace"] ?: "workspace"),
        port = port ?: DEFAULT_PORT,
        web = values["--web"]?.let { Path.of(it) } ?: defaultWeb,
        examples = values["--examples"]?.let { Path.of(it) } ?: defaultExamples,
        localOnly = localOnly
    )
}

/** Starts the server for [app] and waits for it to stop. */
fun startServer(app: StudioApp) {
    studioServer(app).start(wait = true)
}

/**
 * Development only: serves the API and the built pages on 127.0.0.1 for the browser-driven suite
 * (studio-web/dev/README.md). It is not part of Proofset. Provider keys come from a `.env` file in the working
 * directory and from the environment.
 */
fun main(args: Array<String>) {
    useJniFontLayout()
    silenceSdkLogs()

    if (args.any { it == "--help" || it == "-h" }) {
        println(usage)
        return
    }

    val config = try {
        parseStudioArgs(
            args,
            System.getProperty(EXAMPLES_PROPERTY)?.let { Path.of(it) } ?: Path.of("examples"),
            System.getProperty(WEB_PROPERTY)?.let { Path.of(it) }
        )
    } catch (e: StudioUsageException) {
        System.err.println("dev-server: ${e.message}\n\n$usage")
        exitProcess(2)
    }

    val app = try {
        openStudio(config, Path.of(".env"), config.localOnly)
    } catch (e: SeedException) {
        System.err.println("dev-server: ${e.message}")
        exitProcess(1)
    }

    startServer(app)
}
