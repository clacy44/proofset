package io.github.clacy44.creative.studio.api

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.decodeURLPart
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header

/** The header every page of the studio sends with a request that changes something. */
const val STUDIO_REQUEST_HEADER = "X-Studio-Request"

/** The host names the studio answers to. The port is not part of the rule: a development proxy forwards its own. */
private val ownHostNames = setOf("127.0.0.1", "localhost", "[::1]")

private val safeMethods = setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options)

private val hostPattern = Regex("(\\[[0-9a-f:.]+]|[a-z0-9.-]+)(:[0-9]{1,5})?")

/**
 * The host name of a Host header value, lower case and without the port; null when the value is not a host name with an
 * optional port.
 */
internal fun hostNameOf(value: String?): String? = hostPattern
    .matchEntire(value?.trim()?.lowercase() ?: return null)
    ?.groupValues
    ?.get(1)

private fun forbidden(message: String) = ApiException(HttpStatusCode.Forbidden, "forbidden", message)

/**
 * True when [rawPath] (as the client sent it, not decoded) says one thing only. Routing ignores an empty segment and
 * decodes percent-encoding, so "//api/health", "/api//health" and "/%61pi/health" all reach the same route as
 * "/api/health"; a rule that looks at the raw text (as the page-origin rule below does) would then not see them.
 * Refusing every spelling that is not the plain one removes the class. Not plain: a path that does not start with "/",
 * an empty segment (a doubled slash; one trailing slash is allowed), and a percent-encoded character that did not need
 * encoding (a letter, a digit, "-", ".", "_" or "~"). An encoded reserved character (a space, a slash, a colon) keeps
 * its meaning and is left alone. The studio's own pages produce neither.
 */
internal fun pathIsPlain(rawPath: String): Boolean {
    // A request target is a path that starts with a slash; one that does not (a browser never sends one) is not a path
    // of this server.
    if (!rawPath.startsWith("/") || rawPath.contains("//")) return false

    var i = 0
    while (i < rawPath.length) {
        if (rawPath[i] == '%' && i + 2 < rawPath.length) {
            val code = rawPath.substring(i + 1, i + 3).toIntOrNull(16)
            val needless = code != null && code < 128 && code.toChar().let {
                it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-._~"
            }
            if (needless) return false

            i += 3
        } else {
            i++
        }
    }

    return true
}

/**
 * Who may use the server. The studio listens on the loopback address only, but a page from another origin in the same
 * browser can still reach it, and so can a host name that has been pointed at 127.0.0.1. Before those, a path that can
 * be spelled two ways (an empty segment, or a needlessly percent-encoded letter or digit) is answered 404 on every
 * route, see [pathIsPlain]. Four rules, for the API and the web files alike:
 *
 * 1. The Host header must name this machine (127.0.0.1, localhost or [::1], on any port). A request for any other name
 *    is refused,
 *    so a name re-pointed at this machine reads nothing.
 * 2. A request that is not GET, HEAD or OPTIONS must carry [STUDIO_REQUEST_HEADER]. A page from another origin cannot
 *    add a custom header without a preflight request, and this server never answers a preflight with an approval (it
 *    sends no CORS headers at all), so the browser stops the request before it is sent. Text, form and multipart bodies
 *    are the requests a browser sends with no preflight; this rule is what refuses them. Nothing that GET, HEAD or
 *    OPTIONS reaches changes anything.
 * 3. A request under /api that the browser marks as coming from another page (Sec-Fetch-Site: cross-site or same-site)
 *    is refused, so that
 *    a page the owner has open elsewhere cannot make the studio draw a picture even though it cannot read the answer.
 * 4. Every answer forbids being shown inside a frame, being read by another origin's page as a resource, and being
 *    sniffed.
 *
 * A web file path with a colon or a backslash is answered 404 here: the file system would read it as a drive or a
 * folder separator.
 */
val RequestGuard = createApplicationPlugin("RequestGuard") {
    onCall { call ->
        call.response.header("X-Frame-Options", "DENY")
        call.response.header("Content-Security-Policy", "frame-ancestors 'none'")
        call.response.header("Cross-Origin-Resource-Policy", "same-origin")
        call.response.header("X-Content-Type-Options", "nosniff")

        // First of all, because the rules below read the path as the client wrote it and routing reads it another way.
        if (!pathIsPlain(call.request.path())) throw notFound("There is nothing at that address.")

        // Exactly one Host header, naming this machine. HTTP/1.1 requires one and every browser and curl sends it; a
        // request with none, or with two (so that two parts of a proxy chain could read different ones), is refused.
        val hosts = call.request.headers.getAll(HttpHeaders.Host).orEmpty()
        val host = if (hosts.size == 1) hostNameOf(hosts.single()) else null
        if (host == null || host !in ownHostNames) {
            throw forbidden("This studio answers only requests for 127.0.0.1, localhost or [::1].")
        }
        if (call.request.httpMethod !in safeMethods && call.request.headers[STUDIO_REQUEST_HEADER] != "1") {
            throw forbidden(
                "A request that changes something must carry the header $STUDIO_REQUEST_HEADER: 1, which only the " +
                    "studio's own pages send."
            )
        }

        val path = call.request.path()
        val isApi = path.startsWith("/api/") || path == "/api"

        // The browser says which kind of page asked: its own pages (same-origin), the address bar or a link (none), or
        // another page (same-site, cross-site). The studio's data is for its own pages only, so another page's request
        // is refused before any work is done for it. The web files are static and may be linked to from anywhere, so
        // they are not asked. A request with no such header (curl or another program that is not a browser, a browser
        // too old to send it) is let through; a development proxy forwards the browser's own header unchanged, so what
        // it forwards is judged by that header.
        val fetchSite = call.request.headers["Sec-Fetch-Site"]?.trim()?.lowercase()
        if (isApi && fetchSite in setOf("cross-site", "same-site")) {
            throw forbidden("The studio's data is served only to its own pages.")
        }
        if (!isApi) {
            val decoded = path.decodeURLPart()
            if (decoded.any { it == ':' || it == '\\' || it == '\u0000' }) throw notFound("There is no such file.")
        }
    }
}
