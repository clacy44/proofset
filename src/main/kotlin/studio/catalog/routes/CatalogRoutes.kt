package io.github.clacy44.creative.studio.catalog.routes

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.formatProblems
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.bundledFontFile
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.attachment
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.catalog.model.TemplateInfo
import io.github.clacy44.creative.studio.font.routes.fontBrandId
import io.github.clacy44.creative.studio.render.matches
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * The two catalogs that come from the pipeline's resources rather than from the workspace: the template families and
 * the font families. A function each so tests can replace them (the renderer's font loader needs the whole font
 * manifest).
 */
class CatalogSources(
    val templates: () -> List<TemplateInfo>,
    val fonts: () -> List<FontFamilyInfo>,
    /** The TrueType file of a bundled face, or null when there is none (GET /api/fonts/{family}/{weight}). */
    val fontFile: (family: String, weight: Int) -> ByteArray? = { family, weight -> bundledFontFile(family, weight) }
)

/** The template families the pipeline ships, straight from its template catalog (template/Templates.kt). */
fun shippedTemplates(): List<TemplateInfo> = builtInTemplates().map { template ->
    TemplateInfo(
        id = template.id,
        name = template.name,
        description = template.description,
        categories = template.categories
    )
}

fun defaultCatalogSources() = CatalogSources(templates = ::shippedTemplates, fonts = { bundledFonts().families() })

@Serializable
private data class CreateFormatRequest(
    val name: String,
    val width: Int,
    val height: Int
)

private const val MAX_FONT_FAMILY_LENGTH = 64
private val fontWeightPattern = Regex("[0-9]{1,4}")
private val fontFileType = ContentType("font", "ttf")

/** The validator of a font file: the first 16 hex digits of the sha256 of its bytes, quoted. */
private fun fontEtag(bytes: ByteArray) = "\"" + sha256Hex(bytes).take(16) + "\""

/**
 * A bundled face as served: its bytes and their validator, worked out once because a bundled file never changes while
 * the server runs.
 */
private class ServedFont(
    val bytes: ByteArray,
    val etag: String
)

/**
 * Answers with [font]: its validator, how long it may be kept ([cacheControl]), and a 304 when the request already has
 * it.
 */
private suspend fun ApplicationCall.respondFont(font: ServedFont, cacheControl: String) {
    response.header(HttpHeaders.ETag, font.etag)
    response.header(HttpHeaders.CacheControl, cacheControl)

    val seen = request.headers[HttpHeaders.IfNoneMatch]

    if (seen != null && matches(seen, font.etag))
        respond(HttpStatusCode.NotModified)
    else
        respondBytes(font.bytes, fontFileType)
}

/** GET /api/templates (with an optional campaignId), /formats, /fonts and /providers, and the custom formats. */
fun Route.catalogRoutes(app: StudioApp) {
    // Only faces that exist are kept, and the weights are the ones /api/fonts lists, so this stays as small as the
    // bundled set.
    val servedFonts = ConcurrentHashMap<Pair<String, Int>, ServedFont>()

    // The standard designs, and with a campaign the accepted layouts made for its brand: a made layout belongs to the
    // brand it was made for.
    get("/templates") {
        val campaignId = call.request.queryParameters["campaignId"]?.let { requireSlug("campaignId", it) }
        val made = campaignId?.let { app.layoutLibrary.acceptedTemplates(app.campaigns.require(it).brandId) }.orEmpty()
        call.respond(app.catalog.templates() + made)
    }

    // The bundled families, then the fonts added for the studio, then (with a brandId) those added for that brand kit.
    get("/fonts") {
        val brandId = call.fontBrandId(app)

        call.respond(app.catalog.fonts() + withContext(Dispatchers.IO) { app.fontLibrary.families(brandId) })
    }

    // The face itself (bundled, or added for the studio, or added for the brand kit named by brandId), so a page can draw a
    // font choice in that font from the files the renderer draws with. A weight must be one /api/fonts lists: no nearest
    // weight is chosen, and the kit's own font ("brand") is not served.
    get("/fonts/{family}/{weight}") {
        val brandId = call.fontBrandId(app)
        val family = call.parameters["family"].orEmpty()

        if (family.length > MAX_FONT_FAMILY_LENGTH)
            throw badRequest("The font family must be at most $MAX_FONT_FAMILY_LENGTH characters.")

        val weight = call.parameters["weight"]
            ?.takeIf { fontWeightPattern.matches(it) }
            ?.toInt()
            ?.takeIf { it in 1..1000 }
            ?: throw badRequest("The font weight must be a whole number from 1 to 1000.")
        val bundled = servedFonts[family to weight] ?: app.catalog.fontFile(family, weight)?.let { bytes ->
            ServedFont(bytes, fontEtag(bytes)).also { servedFonts[family to weight] = it }
        }

        if (bundled != null) {
            call.respondFont(bundled, "public, max-age=86400")
            return@get
        }

        // A font that is removed and added again can have the same address with other bytes, so an added face is never kept.
        val added = withContext(Dispatchers.IO) { app.fontLibrary.file(brandId, family, weight) }
            ?: throw notFound("There is no bundled font \"$family\" in weight $weight.")

        call.attachment("${added.font.id}.ttf")
        call.respondFont(ServedFont(added.bytes, fontEtag(added.bytes)), "no-cache")
    }

    get("/providers") { call.respond(app.providerService.providers()) }

    route("/formats") {
        get { call.respond(app.formats.all()) }

        post {
            val request = call.receiveBody<CreateFormatRequest>()
            val name = request.name.trim()

            if (name.isEmpty() || name.length > 80)
                throw badRequest("A format needs a name of 1 to 80 characters.")

            val id = "custom-${request.width}x${request.height}"
            val format = Format(
                id = id,
                name = name,
                group = FormatGroup.CUSTOM,
                width = request.width,
                height = request.height,
                inDefaultSet = false
            )
            val problems = formatProblems(format)

            if (problems.isNotEmpty())
                throw badRequest(problems.first())

            if (app.formats.find(id) != null)
                throw conflict("conflict", "A format of ${request.width} x ${request.height} px already exists.")

            app.formats.add(format)
            call.respond(HttpStatusCode.Created, format)
        }

        delete("/{formatId}") {
            val id = call.slug("formatId")

            if (app.formats.presets().any { it.id == id })
                throw badRequest("\"$id\" is one of the built-in formats and cannot be deleted.")

            if (app.formats.custom().none { it.id == id })
                throw notFound("There is no custom format $id.")

            val users = app.campaigns.all().filter { id in it.formatIds }

            if (users.isNotEmpty())
                throw conflict(
                    "conflict",
                    "That format is a deliverable of: ${users.joinToString { it.name }}.",
                    detailsOf("campaignIds", users.map { it.id })
                )

            app.formats.remove(id)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
