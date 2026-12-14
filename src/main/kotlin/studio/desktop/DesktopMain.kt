package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.pipeline.generate.silenceSdkLogs
import io.github.clacy44.creative.pipeline.render.text.useJniFontLayout
import io.github.clacy44.creative.pipeline.utils.settingsFrom
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.openStudio
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import io.github.clacy44.creative.studio.workspace.seed.willSeed
import java.io.IOException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val WATCHDOG_MS = 10_000L
private const val EDGE_DATA_DIR_PROPERTY = "org.eclipse.swt.browser.EdgeDataDir"

private const val EXIT_FAILED = 1
private const val EXIT_USAGE = 2

/** Where the program is between its start and its end. Changed on the window's thread only. */
private enum class Phase { STARTING, RUNNING, FAILED }

/** The running application: the window, the lock and, once they exist, the studio and its server. */
private class Desktop(
    private val home: DesktopHome,
    private val lock: InstanceLock
) {

    private var phase = Phase.STARTING
    private var closing = false
    private var app: StudioApp? = null
    private var server: DesktopServer? = null
    private val window = StudioWindow(::onCloseRequested)

    fun run() {
        val workspaceWillSeed = willSeed(Workspace(home.workspace))

        val message = if (workspaceWillSeed)
            "Preparing the two example campaigns. This happens on the first start only."
        else
            "Starting Proofset\u2026"

        window.showStart(message)
        thread(name = "studio-start", isDaemon = true) { startStudio() }
        window.run()

        // The loop ended without a Close event (Windows logoff or shutdown: SWT disposes the display itself), so
        // finish() never ran.
        shutDown(exitCode = 0, disposeWindow = false)
    }

    /**
     * On the thread "studio-start": opens the studio (seeding the first time), starts the server, then hands the result
     * to the window's thread.
     */
    private fun startStudio() {
        try {
            val web = appFolder().resolve("web")
            val indexFile = web.resolve("index.html")
            check(Files.isRegularFile(indexFile)) { "The pages of Proofset are missing: $indexFile does not exist." }
            desktopLog.info(startLine(home, settingsFrom(home.envFile, System.getenv())))

            val config = StudioConfig(
                workspace = home.workspace,
                port = DESKTOP_PORT,
                web = web,
                examples = appFolder().resolve("examples")
            )
            val opened = openStudio(config, home.envFile)
            val started = startDesktopServer(opened)
            desktopLog.info("The studio answers on 127.0.0.1:{}", started.port)

            window.post { onStarted(opened, started) }
        } catch (e: SeedException) {
            desktopLog.error("Proofset could not start: {}", e.message)
            window.post { onFailed(e.message ?: "The workspace could not be prepared.") }
        } catch (e: Throwable) {
            desktopLog.error("Proofset could not start", e)
            window.post { onFailed(e.message ?: e.javaClass.simpleName) }
        }
    }

    private fun onStarted(opened: StudioApp, started: DesktopServer) {
        app = opened
        server = started

        if (closing)
            finish(exitCode = 0)

        phase = Phase.RUNNING

        if (!window.showPage(started.port))
            phase = Phase.FAILED
    }

    private fun onFailed(reason: String) {
        if (closing)
            finish(EXIT_FAILED)

        phase = Phase.FAILED
        window.showError("Proofset could not start.\n\n$reason\n\nThe log is in ${home.logFile}.")
    }

    /** The person closed the window. */
    private fun onCloseRequested() {
        when (phase) {
            // Nothing is shown yet and the first start may be seeding: an interrupted seed leaves a folder the next
            // start refuses, so wait for it.
            Phase.STARTING -> {
                closing = true
                window.hide()
            }
            Phase.FAILED -> finish(EXIT_FAILED)
            Phase.RUNNING -> if (mayClose()) finish(exitCode = 0)
        }
    }

    private fun mayClose(): Boolean {
        val question = closeQuestion(window.unsavedPage(), activeJobs())
        return question == null || window.confirm(question)
    }

    private fun activeJobs(): Int = try {
        app?.jobs?.all()?.count { it.status.isActive } ?: 0
    } catch (e: Exception) {
        desktopLog.warn("The running jobs could not be counted: {}", e.message)
        0
    }

    /**
     * Ends the program: window, server, lock. A watchdog halts the JVM if any of that hangs, so that no invisible
     * process keeps the lock.
     */
    private fun finish(exitCode: Int): Nothing = shutDown(exitCode, disposeWindow = true)

    /** The stop sequence; [disposeWindow] is false when the window is already gone. */
    private fun shutDown(exitCode: Int, disposeWindow: Boolean): Nothing {
        thread(name = "shutdown-watchdog", isDaemon = true) {
            Thread.sleep(WATCHDOG_MS)
            Runtime.getRuntime().halt(EXIT_FAILED)
        }

        desktopLog.info("Proofset stops.")

        if (disposeWindow)
            runCatching { window.dispose() }

        runCatching { server?.stop() }.onFailure { desktopLog.warn("The server did not stop cleanly", it) }

        lock.close()
        exitProcess(exitCode)
    }
}

private fun refuse(message: String, exitCode: Int): Nothing {
    val kind = if (exitCode == 0) NoticeKind.INFORMATION else NoticeKind.ERROR
    showNotice(message, kind)
    exitProcess(exitCode)
}

fun main(args: Array<String>) {
    useJniFontLayout()
    silenceSdkLogs()

    val parsed = try {
        parseDesktopArgs(args)
    } catch (e: DesktopUsageException) {
        refuse("${e.message}\n\n$DESKTOP_USAGE", EXIT_USAGE)
    }

    val home = try {
        DesktopHome(dataFolderFor(parsed, System.getenv()))
    } catch (e: DesktopHomeException) {
        refuse(e.message ?: "", EXIT_FAILED)
    }

    val taken = try {
        home.create()
        takeInstanceLock(home.lockFile)
    } catch (e: IOException) {
        refuse("Proofset cannot use the data folder ${home.data}: ${e.message}", EXIT_FAILED)
    }

    val lock = taken ?: refuse(message = "Proofset is already running.", exitCode = 0)

    // Before anything makes a logger: the studio's own logback.xml writes to the console, which is now the log file.
    // After the lock is known to be ours: a second start must not move the running instance's log aside.
    try {
        redirectConsoleToLog(home)
    } catch (e: IOException) {
        lock.close()
        refuse("Proofset cannot write its log in ${home.logs}: ${e.message}", EXIT_FAILED)
    }

    Thread.setDefaultUncaughtExceptionHandler { failing, error ->
        desktopLog.error("Uncaught exception in {}", failing.name, error)
    }
    System.setProperty(EDGE_DATA_DIR_PROPERTY, home.webView2.toString())

    try {
        Desktop(home, lock).run()
    } catch (e: Throwable) {
        desktopLog.error("Proofset stopped unexpectedly", e)
        lock.close()
        exitProcess(EXIT_FAILED)
    }
}
