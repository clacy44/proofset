package io.github.clacy44.creative.studio.font.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requirePrefixedId
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.api.tooLargeFile
import io.github.clacy44.creative.studio.asset.routes.readLimited
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.model.MAX_FONT_BYTES
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLDecodeException
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.decodeURLPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Ktor also limits each multipart part, files included, from the part's declared length; this is far above the 10 MB rule
// so that readLimited decides (and so a part that declares no length is still stopped while it streams).
private const val PART_LIMIT = 1L shl 30

private const val NOT_MULTIPART = "Adding a font is a multipart/form-data request with a \"file\" part and a \"rights\" field."
private const val NO_FILE = "The request has no \"file\" part."
private const val ONE_FILE = "Send one font file at a time."
private const val NO_RIGHTS = "Confirm the font's license first: the studio adds a font only when you confirm that your license lets you use it in the ads you make and publish."
private const val RIGHTS_CONFIRMED = "confirmed"

/** The "file" part of a font upload, read at most [MAX_FONT_BYTES] long, and the person's confirmation of the license. */
private class FontUpload(
    val bytes: ByteArray,
    val rights: String?
)

/** The font file of a multipart upload. Its name is never read: the stored name is made by the studio. */
private suspend fun ApplicationCall.receiveFontUpload(): FontUpload {
    if (!request.contentType().match(ContentType.MultiPart.FormData))
        throw badRequest(NOT_MULTIPART)

    var bytes: ByteArray? = null
    var rights: String? = null

    try {
        receiveMultipart(formFieldLimit = PART_LIMIT).forEachPart { part ->
            try {
                when (part) {
                    is PartData.FileItem if part.name == "file" -> {
                        if (bytes != null)
                            throw badRequest(ONE_FILE)

                        bytes = readLimited(part.provider(), MAX_FONT_BYTES)
                    }
                    is PartData.FormItem if part.name == "rights" -> rights = part.value
                    else -> {}
                }
            } finally {
                part.release()
            }
        }
    } catch (e: IOException) {
        if (e.message?.contains("exceeds limit") == true)
            throw tooLargeFile(MAX_FONT_BYTES)

        throw e
    }

    return FontUpload(bytes ?: throw badRequest(NO_FILE), rights)
}

private const val FONTS_PATH = "studio-fonts"
private const val KIT_SEGMENTS = 4

/**
 * The segments of [path] as the router reads them: each one decoded from its percent-encoded form, the empty ones and
 * the "." ones left out, and ".." taking the one before it away. Null when a segment is not validly encoded.
 */
private fun segmentsOf(path: String): List<String>? {
    val kept = ArrayDeque<String>()

    for (raw in path.split('/')) {
        val segment = try {
            raw.decodeURLPart()
        } catch (_: URLDecodeException) {
            return null
        }

        when (segment) {
            "", "." -> {}
            ".." -> kept.removeLastOrNull()
            else -> kept.addLast(segment)
        }
    }

    return kept
}

/**
 * True when [path] is where a font is uploaded to, however it is written (percent-encoded, with a trailing slash or
 * with dot segments): the studio's fonts, or the fonts of one brand kit.
 */
fun isFontUploadPath(path: String): Boolean {
    val segments = segmentsOf(path) ?: return false

    return segments == listOf("api", FONTS_PATH) ||
        segments.size == KIT_SEGMENTS && segments[0] == "api" && segments[1] == "brands" && segments[3] == "fonts"
}

/** The brand kit a request names in its brandId query parameter, or null when it names none; 404 when there is no such kit. */
internal fun ApplicationCall.fontBrandId(app: StudioApp): String? {
    val brandId = request.queryParameters["brandId"]?.let { requireSlug("brandId", it) } ?: return null

    if (!app.brands.exists(brandId))
        throw notFound("There is no brand kit $brandId.")

    return brandId
}

/**
 * The fonts people add: GET, POST and DELETE under /studio-fonts (every brand kit can use them) and under
 * /brands/{brandId}/fonts (that brand kit alone). What a font is drawn with, and the list the pickers read, are served
 * by the catalog routes (/fonts).
 */
fun Route.fontRoutes(app: StudioApp) {
    route("/$FONTS_PATH") { fontEndpoints(app) { FontScope.Studio } }

    route("/brands/{brandId}/fonts") {
        fontEndpoints(app) { call ->
            val brandId = call.slug("brandId")

            if (!app.brands.exists(brandId))
                throw notFound("There is no brand kit $brandId.")

            FontScope.Kit(brandId)
        }
    }
}

private fun Route.fontEndpoints(app: StudioApp, scopeOf: (ApplicationCall) -> FontScope) {
    get {
        val scope = scopeOf(call)

        call.respond(withContext(Dispatchers.IO) { app.fontLibrary.views(scope) })
    }

    post {
        val scope = scopeOf(call)
        val upload = call.receiveFontUpload()

        if (upload.rights != RIGHTS_CONFIRMED)
            throw badRequest(NO_RIGHTS)

        call.respond(HttpStatusCode.Created, app.fontLibrary.add(scope, upload.bytes, app.fontInUse::changedBy, app.fontSettle::settle))
    }

    delete("/{fontId}") {
        val scope = scopeOf(call)
        val fontId = requirePrefixedId("fontId", call.parameters["fontId"], "font")

        app.fontLibrary.remove(
            scope,
            fontId,
            app.fontInUse::refusal,
            app.hooks.fontRemovalChecked,
            app.fontInUse::changedBy,
            app.fontSettle::settle
        )
        call.respond(HttpStatusCode.NoContent)
    }
}
