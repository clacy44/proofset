package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_KEY_SETTING
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintStream
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import org.slf4j.Logger
import org.slf4j.LoggerFactory

const val DESKTOP_USAGE = "Usage: Proofset [--data <folder>]"

/** A command-line mistake, worded for the person who made it. */
class DesktopUsageException(message: String) : Exception(message)

/** The folder the application cannot be given: nothing says where the data goes. */
class DesktopHomeException(message: String) : Exception(message)

/** What the command line asked for: [data] is the folder from --data, or null for the default under %LOCALAPPDATA%. */
data class DesktopArgs(val data: Path?)

/** Reads `--data <folder>` and `--data=<folder>`. Anything else throws [DesktopUsageException]. */
fun parseDesktopArgs(args: Array<String>): DesktopArgs {
    var data: Path? = null
    var i = 0

    while (i < args.size) {
        if (args[i].substringBefore("=") != "--data")
            throw DesktopUsageException("unknown option \"${args[i]}\"")

        val value = if ("=" in args[i]) args[i].substringAfter("=") else args.getOrNull(++i)

        if (value.isNullOrBlank())
            throw DesktopUsageException("--data needs a folder")

        data = try {
            Path.of(value)
        } catch (_: InvalidPathException) {
            throw DesktopUsageException("--data is not a usable folder name: \"$value\"")
        }
        i++
    }

    return DesktopArgs(data)
}

/** The data folder: the one --data named, else `Proofset` under LOCALAPPDATA of [environment]. */
fun dataFolderFor(args: DesktopArgs, environment: Map<String, String>): Path {
    args.data?.let { return it.toAbsolutePath().normalize() }

    val localAppData = environment["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: throw DesktopHomeException("The LOCALAPPDATA setting is missing, so Proofset does not know where to keep its data. Start it with --data <folder>.")

    return Path.of(localAppData, "Proofset").toAbsolutePath().normalize()
}

/** Where everything the application writes lives, below one folder. Nothing is ever written beside the program. */
class DesktopHome(val data: Path) {
    val workspace: Path = data.resolve("workspace")
    val envFile: Path = data.resolve(".env")
    val logs: Path = data.resolve("logs")
    val logFile: Path = logs.resolve("studio.log")
    val previousLogFile: Path = logs.resolve("studio.previous.log")
    val webView2: Path = data.resolve("WebView2")
    val lockFile: Path = data.resolve("proofset.lock")

    /** Makes the folders that must exist before anything else; the workspace is made by the first start. */
    fun create() {
        Files.createDirectories(logs)
        Files.createDirectories(webView2)
    }
}

/** The folder that holds the jar [location] points into (or [location] itself when classes are run from a folder). */
fun appFolderOf(location: Path): Path = if (Files.isDirectory(location)) location else location.toAbsolutePath().parent

/**
 * The folder of the jar the program was loaded from: `app\` in the packaged image. The pages are in its `web`, the
 * examples in its `examples`.
 */
fun appFolder(): Path = appFolderOf(Path.of(DesktopHome::class.java.protectionDomain.codeSource.location.toURI()))

/** The instance lock: held for as long as the application runs, so that a second start never reaches the workspace. */
class InstanceLock internal constructor(
    private val channel: FileChannel,
    private val lock: FileLock
) : AutoCloseable {

    override fun close() {
        try {
            lock.release()
        } catch (_: IOException) {
        }

        try {
            channel.close()
        } catch (_: IOException) {
        }
    }
}

/** The lock on [file], or null when another instance (or another holder in this process) has it. */
fun takeInstanceLock(file: Path): InstanceLock? {
    val channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)

    val lock = try {
        channel.tryLock()
    } catch (_: OverlappingFileLockException) {
        null
    }

    if (lock == null) {
        channel.close()
        return null
    }

    return InstanceLock(channel, lock)
}

/**
 * Keeps the last run's log as studio.previous.log and points System.out and System.err at a new studio.log (UTF-8,
 * flushed at every line). Must run before anything makes a logger: logback's console appender then writes into the
 * file. Returns the stream.
 */
fun redirectConsoleToLog(home: DesktopHome): PrintStream {
    if (Files.exists(home.logFile)) {
        try {
            Files.move(home.logFile, home.previousLogFile, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {
            // The old log stays where it is and is written over; losing it is better than not starting.
        }
    }

    val stream = PrintStream(FileOutputStream(home.logFile.toFile()), true, Charsets.UTF_8)
    System.setOut(stream)
    System.setErr(stream)

    return stream
}

/**
 * The desktop program's own log lines. Made on first use, which is after [redirectConsoleToLog]: no logger may exist
 * before that.
 */
val desktopLog: Logger by lazy { LoggerFactory.getLogger("desktop") }

/**
 * The first log line: which folder the data is in and, for each provider key, only whether it is set. Never the value.
 */
fun startLine(home: DesktopHome, settings: Map<String, String>): String {
    fun state(name: String) = if (settings[name].isNullOrBlank()) "not set" else "set"

    return "Proofset starts. Data folder: ${home.data}. $GEMINI_KEY_SETTING ${state(GEMINI_KEY_SETTING)}, $OPENAI_KEY_SETTING ${state(OPENAI_KEY_SETTING)}, $PHOTOROOM_KEY_SETTING ${state(PHOTOROOM_KEY_SETTING)}."
}
