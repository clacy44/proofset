package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.studio.loopbackOrigin
import java.io.ByteArrayInputStream
import org.eclipse.swt.SWT
import org.eclipse.swt.SWTError
import org.eclipse.swt.SWTException
import org.eclipse.swt.browser.Browser
import org.eclipse.swt.browser.LocationAdapter
import org.eclipse.swt.browser.LocationEvent
import org.eclipse.swt.browser.ProgressAdapter
import org.eclipse.swt.browser.ProgressEvent
import org.eclipse.swt.graphics.Color
import org.eclipse.swt.graphics.Font
import org.eclipse.swt.graphics.Image
import org.eclipse.swt.layout.GridData
import org.eclipse.swt.layout.GridLayout
import org.eclipse.swt.program.Program
import org.eclipse.swt.widgets.Composite
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Label
import org.eclipse.swt.widgets.MessageBox
import org.eclipse.swt.widgets.Shell
import org.eclipse.swt.widgets.Text

// SWT is imported in this file only; everything that can be decided without a window is in WindowRules.kt.
private const val PROGRAM_NAME = "Proofset"
private const val COVER_FONT_POINTS = 16
private const val COVER_LIMIT_MS = 20_000
private const val HOLDER_LIMIT_MS = 10_000
private const val PAPER_RED = 0xf3
private const val PAPER_GREEN = 0xee
private const val PAPER_BLUE = 0xe4

/** How a [showNotice] box looks. */
enum class NoticeKind { INFORMATION, ERROR }

/**
 * A native message box with one OK button, before there is a window (a usage mistake, a second start). Returns when the
 * person closes it.
 */
fun showNotice(message: String, kind: NoticeKind) {
    val display = Display()

    try {
        val parent = Shell(display)
        val icon = if (kind == NoticeKind.ERROR) SWT.ICON_ERROR else SWT.ICON_INFORMATION
        val box = MessageBox(parent, SWT.OK or icon)

        box.text = PROGRAM_NAME
        box.message = message
        box.open()
    } finally {
        display.dispose()
    }
}

/**
 * The one window: a Shell that shows a start screen, then the studio's pages in an Edge (WebView2) Browser, or an error
 * screen. [onCloseRequested] is told when the person closes the window; the window does not close by itself (the host
 * decides, see DesktopMain). Everything here must be called on the thread that made the window, except [post].
 */
class StudioWindow(private val onCloseRequested: () -> Unit) {
    private val display = Display()
    private val shell = Shell(display, SWT.SHELL_TRIM)
    private val paper = Color(display, PAPER_RED, PAPER_GREEN, PAPER_BLUE)
    private val coverFont = Font(display, "Segoe UI", COVER_FONT_POINTS, SWT.NORMAL)
    private val icons: List<Image> = markSizes.map { Image(display, ByteArrayInputStream(markPng(it))) }
    private var cover: Composite? = null
    private var errorText: Text? = null
    private var browser: Browser? = null

    init {
        shell.text = PROGRAM_NAME
        shell.setImages(icons.toTypedArray())
        shell.background = paper

        val wanted = shell.computeTrim(0, 0, CLIENT_WIDTH, CLIENT_HEIGHT)
        val area = display.primaryMonitor.clientArea
        val size = fitToScreen(WindowSize(wanted.width, wanted.height), area.width, area.height)
        shell.setSize(size.width, size.height)
        shell.setLocation(area.x + (area.width - size.width) / 2, area.y + (area.height - size.height) / 2)

        val smallest = shell.computeTrim(0, 0, MIN_CLIENT_WIDTH, MIN_CLIENT_HEIGHT)
        shell.setMinimumSize(smallest.width, smallest.height)

        shell.addListener(SWT.Resize) { fillShell() }
        shell.addListener(SWT.Close) { event ->
            event.doit = false
            onCloseRequested()
        }
        shell.addDisposeListener {
            icons.forEach { it.dispose() }
            coverFont.dispose()
            paper.dispose()
        }
    }

    private fun fillShell() {
        val bounds = shell.clientArea
        shell.children.forEach { it.setBounds(bounds) }
    }

    /** Shows the window with [message] on the page's paper color, until the page has loaded. */
    fun showStart(message: String) {
        val screen = Composite(shell, SWT.NONE)
        screen.background = paper
        screen.layout = GridLayout(1, false)

        val label = Label(screen, SWT.WRAP or SWT.CENTER)
        label.background = paper
        label.font = coverFont
        label.text = message
        label.layoutData = GridData(SWT.CENTER, SWT.CENTER, true, true)

        cover = screen
        fillShell()
        shell.open()
    }

    /**
     * Creates the Browser and navigates to the studio on [port]; the start screen stays over it until the page has
     * loaded. Returns false after showing the error screen, when the browser cannot be made (the WebView2 runtime is
     * missing).
     */
    fun showPage(port: Int): Boolean {
        val origin = appOrigin(port)

        val page = try {
            Browser(shell, SWT.EDGE)
        } catch (e: SWTError) {
            showError(missingRuntimeText(e))
            return false
        } catch (e: SWTException) {
            showError(missingRuntimeText(e))
            return false
        }

        browser = page
        disablePageContextMenu(page)
        page.addTitleListener { event -> windowTitle(event.title)?.let { shell.text = it } }
        page.addLocationListener(topLevelNavigations(origin))
        page.addOpenWindowListener { event ->
            // Required first: a request that no Browser answers would otherwise open as a free WebView2 popup that
            // route() never sees.
            event.required = true

            try {
                event.browser = newWindowHolder(origin)
            } catch (e: Exception) {
                desktopLog.warn("A new window was requested and could not be held; it is cancelled: {}", e.message)
            }
        }
        page.addProgressListener(object : ProgressAdapter() {
            override fun completed(event: ProgressEvent) = removeCover()
        })

        cover?.moveAbove(null)
        fillShell()
        display.timerExec(COVER_LIMIT_MS) { removeCover() }
        page.url = loopbackOrigin(port)

        return true
    }

    private fun missingRuntimeText(e: Throwable): String =
        "Proofset cannot show its pages because the Microsoft Edge WebView2 Runtime could not be started. " +
            "Windows 11 includes it; on an older Windows, install it from Microsoft (search for \"WebView2 Runtime\").\n\n${e.message}"

    /** The page's own right-click menu is off. Remove this one line to give it back. */
    private fun disablePageContextMenu(page: Browser) = page.addListener(SWT.MenuDetect) { event -> event.doit = false }

    private fun removeCover() {
        cover?.takeUnless { it.isDisposed }?.dispose()
        cover = null
    }

    /** Applies [route] to every navigation of the page itself (not of frames inside it). */
    private fun topLevelNavigations(origin: Origin) = object : LocationAdapter() {
        override fun changing(event: LocationEvent) {
            if (!event.top)
                return

            val decided = route(event.location, origin)

            if (decided !is Route.Stay)
                event.doit = false

            carryOut(event.location, decided)
        }
    }

    /**
     * What window.open and target=_blank get: SWT needs a Browser to hand the page, so it is a throw-away one in a
     * Shell that is never opened. Everything it is asked to load is cancelled; the first real address is routed, and
     * the holder is then disposed.
     */
    private fun newWindowHolder(origin: Origin): Browser {
        val home = Shell(display)
        val holder = Browser(home, SWT.EDGE)

        // A window opened from inside the holder is cancelled too; without this answer it would be a free popup.
        holder.addOpenWindowListener { it.required = true }
        var decided = false
        holder.addLocationListener(object : LocationAdapter() {
            override fun changing(event: LocationEvent) {
                event.doit = false

                if (decided || event.location == "about:blank")
                    return

                decided = true
                carryOut(event.location, routePopup(event.location, origin))
                display.asyncExec { if (!home.isDisposed) home.dispose() }
            }
        })

        display.timerExec(HOLDER_LIMIT_MS) { if (!home.isDisposed) home.dispose() }

        return holder
    }

    private fun carryOut(address: String, decided: Route) {
        when (decided) {
            Route.Stay -> {}
            is Route.DefaultBrowser -> if (Program.launch(decided.address)) {
                desktopLog.info("Handed to the default browser: {}", decided.address.take(LOGGED_ADDRESS))
            } else {
                desktopLog.warn("The default browser could not be started for {}", decided.address.take(LOGGED_ADDRESS))
            }
            is Route.Refused -> desktopLog.info("Refused to open {}: {}", address.take(LOGGED_ADDRESS), decided.reason)
        }
    }

    /** Replaces everything in the window with [message], which can be selected and copied. */
    fun showError(message: String) {
        removeCover()
        browser?.takeUnless { it.isDisposed }?.dispose()
        browser = null
        errorText?.takeUnless { it.isDisposed }?.dispose()

        val text = Text(shell, SWT.MULTI or SWT.READ_ONLY or SWT.WRAP or SWT.V_SCROLL)
        text.background = paper
        text.font = coverFont
        text.text = message

        errorText = text
        fillShell()

        if (!shell.isVisible)
            shell.open()
    }

    /** Takes the window off the screen without ending anything. */
    fun hide() {
        shell.isVisible = false
    }

    /**
     * Asks the page whether it holds changes that are not saved: SWT's Edge never sends the page its beforeunload on
     * close, and the editor and the brand page rely on it. This is the only call the host makes into the page. An error
     * counts as no.
     */
    fun unsavedPage(): Boolean {
        val page = browser?.takeUnless { it.isDisposed } ?: return false

        return try {
            page.evaluate("return !window.dispatchEvent(new Event('beforeunload', {cancelable: true}))") == true
        } catch (e: Exception) {
            desktopLog.warn("The page could not be asked about unsaved changes: {}", e.message)
            false
        }
    }

    /** A native OK/Cancel box with [question]; true when the person chose OK. */
    fun confirm(question: String): Boolean {
        val box = MessageBox(shell, SWT.OK or SWT.CANCEL or SWT.ICON_QUESTION)
        box.text = PROGRAM_NAME
        box.message = question

        return box.open() == SWT.OK
    }

    /** Runs [action] on the window's thread; safe from any thread, and quiet when the window is already gone. */
    fun post(action: () -> Unit) {
        if (!display.isDisposed)
            display.asyncExec { action() }
    }

    /**
     * The event loop. An exception thrown while handling an event is logged and the loop goes on. Returns when the
     * window is disposed.
     */
    fun run() {
        while (!shell.isDisposed) {
            try {
                if (!display.readAndDispatch())
                    display.sleep()
            } catch (e: Throwable) {
                desktopLog.error("An event could not be handled", e)
            }
        }
    }

    /** Disposes the window and the display. */
    fun dispose() {
        if (!display.isDisposed)
            display.dispose()
    }
}

private const val LOGGED_ADDRESS = 200
