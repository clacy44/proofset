package io.github.clacy44.creative.studio.desktop

import java.net.URI
import java.net.URISyntaxException

/**
 * Scheme, host and port of an address; a port the address leaves out is the scheme's own (80 for http, 443 for https).
 */
data class Origin(
    val scheme: String,
    val host: String,
    val port: Int
)

/** The origin of the studio server on [port], which is what the window may show. */
fun appOrigin(port: Int): Origin = Origin("http", "127.0.0.1", port)

/** Where an address that the window was asked to go to ends up. */
sealed interface Route {
    /** The window shows it. */
    data object Stay : Route

    /**
     * The window stays where it is and the person's default browser opens [address], a normalized http or https
     * address.
     */
    data class DefaultBrowser(val address: String) : Route

    /** Nothing happens; [reason] goes to the log. */
    data class Refused(val reason: String) : Route
}

private val webSchemes = mapOf("http" to 80, "https" to 443)

/** The origin of an http or https address, or null for any other address (or one with no host). */
private fun originOf(uri: URI): Origin? {
    val scheme = uri.scheme?.lowercase() ?: return null
    val defaultPort = webSchemes[scheme] ?: return null
    val host = uri.host ?: return null

    val port = if (uri.port == -1) defaultPort else uri.port
    return Origin(scheme, host.lowercase(), port)
}

private fun parse(address: String): URI? = try {
    URI(address)
} catch (_: URISyntaxException) {
    null
}

/**
 * RFC 3986 section 5.2.4 for an http or https path: "." and ".." segments are resolved, empty segments are kept
 * (URI.normalize would collapse them, which turns the address in
 * https://web.archive.org/web/2024/https://other.example/ into a different one).
 */
private fun withoutDotSegments(path: String): String {
    val kept = mutableListOf<String>()
    val parts = path.split("/")

    parts.forEachIndexed { index, part ->
        val last = index == parts.lastIndex

        when (part) {
            "." -> if (last) kept += ""
            ".." -> {
                if (kept.size > 1)
                    kept.removeAt(kept.lastIndex)

                if (last)
                    kept += ""
            }
            else -> kept += part
        }
    }

    return kept.joinToString("/")
}

/**
 * [uri] with the scheme in lower case and dot segments resolved, everything else as it was given: what is handed to the
 * default browser.
 */
private fun normalized(uri: URI): String {
    val scheme = uri.scheme.lowercase()
    val authority = uri.rawAuthority?.let { "//$it" } ?: ""
    val path = withoutDotSegments(uri.rawPath.orEmpty())
    val query = uri.rawQuery?.let { "?$it" } ?: ""
    val fragment = uri.rawFragment?.let { "#$it" } ?: ""

    return "$scheme:$authority$path$query$fragment"
}

/**
 * Decides what a navigation of the window to [address] does. Only the studio's own origin stays in the window; any
 * other http or https address goes to the default browser; everything else (file:, javascript:, data:, a custom
 * protocol, an address that does not parse) is refused. about:blank and a blob: address made by the studio's own pages
 * stay.
 */
fun route(address: String, appOrigin: Origin): Route {
    val uri = parse(address) ?: return Route.Refused("the address does not parse")

    return when (uri.scheme?.lowercase()) {
        "http", "https" -> {
            val origin = originOf(uri) ?: return Route.Refused("the address has no host")

            if (origin == appOrigin)
                Route.Stay
            else
                Route.DefaultBrowser(normalized(uri))
        }
        "about" -> {
            if (uri.rawSchemeSpecificPart == "blank")
                Route.Stay
            else
                Route.Refused("only about:blank is allowed")
        }
        "blob" -> {
            val inner = parse(uri.rawSchemeSpecificPart)?.let(::originOf)

            if (inner == appOrigin)
                Route.Stay
            else
                Route.Refused("a blob address of another origin")
        }
        else -> Route.Refused("the scheme ${uri.scheme ?: "(none)"} is not allowed")
    }
}

/**
 * Decides what a new window (window.open, a link with target=_blank) does. The window that was asked for is never
 * shown: the first address it is given is taken, and an http or https address, the studio's own included, goes to the
 * default browser. Anything else is refused.
 */
fun routePopup(address: String, appOrigin: Origin): Route {
    val decided = route(address, appOrigin)

    if (decided !is Route.Stay)
        return decided

    val uri = parse(address) ?: return Route.Refused("the address does not parse")
    val isWebAddress = uri.scheme?.lowercase() in webSchemes

    return if (isWebAddress) Route.DefaultBrowser(normalized(uri)) else Route.Refused("a new window is never shown")
}

private val addressTitle = Regex("""^(?:[A-Za-z][A-Za-z0-9+.-]*://\S*|(?:127\.0\.0\.1|localhost)(?::\d+)?(?:/\S*)?)$""")

/**
 * The window title for the page title [pageTitle], or null to keep the title as it is: a blank title and one that is
 * only an address are ignored.
 */
fun windowTitle(pageTitle: String?): String? {
    val title = pageTitle?.trim().orEmpty()
    return title.takeIf { it.isNotEmpty() && !addressTitle.matches(it) }
}

/** The size the window opens at. */
data class WindowSize(
    val width: Int,
    val height: Int
)

const val CLIENT_WIDTH = 1440
const val CLIENT_HEIGHT = 900
const val MIN_CLIENT_WIDTH = 1024
const val MIN_CLIENT_HEIGHT = 640
private const val SHARE_OF_SCREEN_PERCENT = 90

/** [wanted] limited to 90% of the monitor's client area of [areaWidth] x [areaHeight]. */
fun fitToScreen(wanted: WindowSize, areaWidth: Int, areaHeight: Int): WindowSize =
    WindowSize(
        minOf(wanted.width, areaWidth * SHARE_OF_SCREEN_PERCENT / 100),
        minOf(wanted.height, areaHeight * SHARE_OF_SCREEN_PERCENT / 100)
    )

/**
 * The question to ask before the window closes, or null when it can close at once. [unsavedPage] is the page's own
 * answer (the editor and the brand page hold changes that are not saved); [activeJobs] is how many jobs are queued or
 * running.
 */
fun closeQuestion(unsavedPage: Boolean, activeJobs: Int): String? {
    val sentences = buildList {
        if (unsavedPage)
            add("This page has changes that are not saved. They will be lost if you close Proofset.")

        if (activeJobs == 1)
            add("A job is still running. If you close Proofset now it will show as failed at the next start.")

        if (activeJobs > 1)
            add("$activeJobs jobs are still running. If you close Proofset now they will show as failed at the next start.")
    }
    return if (sentences.isEmpty()) null else sentences.joinToString(" ") + "\n\nClose Proofset anyway?"
}
