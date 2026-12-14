package io.github.clacy44.creative.studio.asset.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.MAX_JSON_BODY_BYTES
import io.github.clacy44.creative.studio.api.assetId
import io.github.clacy44.creative.studio.api.attachment
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.decodeBody
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.receiveBodyOr
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.tooLarge
import io.github.clacy44.creative.studio.api.tooLargeFile
import io.github.clacy44.creative.studio.asset.AssetAcceptance
import io.github.clacy44.creative.studio.asset.image.MAX_UPLOAD_BYTES
import io.github.clacy44.creative.studio.asset.image.displayName
import io.github.clacy44.creative.studio.asset.image.extensionOf
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AcceptAssetRequest
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetPatch
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.AssetUploadMeta
import io.github.clacy44.creative.studio.asset.model.Dependent
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetQuery
import io.github.clacy44.creative.studio.asset.store.AssetSort
import io.github.clacy44.creative.studio.asset.store.DEFAULT_ASSET_PAGE
import io.github.clacy44.creative.studio.asset.store.MAX_ASSET_PAGE
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The most characters of an asset's name, on every route that makes or names one. */
internal const val MAX_ASSET_NAME = 120
private const val MAX_TAGS = 20
private const val MAX_TAG_LENGTH = 40
private const val MAX_DESCRIPTION = 2000
// Ktor also limits each multipart part, files included, from the part's declared length; this is far above the 25 MB
// rule so that readLimited decides (and so a part that declares no length is still stopped while it streams).
private const val PART_LIMIT = 1L shl 30

private fun cleanName(raw: String): String {
    val name = raw.filterNot { Character.isISOControl(it) }.trim()

    if (name.isEmpty())
        throw badRequest("A name must not be blank.")

    if (name.length > MAX_ASSET_NAME)
        throw badRequest("A name is at most $MAX_ASSET_NAME characters.")

    return name
}

private fun cleanTags(tags: List<String>): List<String> {
    val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    if (cleaned.size > MAX_TAGS)
        throw badRequest("An asset has at most $MAX_TAGS tags.")

    if (cleaned.any { it.length > MAX_TAG_LENGTH })
        throw badRequest("A tag is at most $MAX_TAG_LENGTH characters.")

    return cleaned
}

private fun cleanDescription(text: String): String {
    if (text.length > MAX_DESCRIPTION)
        throw badRequest("A description is at most $MAX_DESCRIPTION characters.")

    return text.trim()
}

/** Reads a part's bytes, giving up with 413 as soon as more than the limit has been seen. */
internal suspend fun readLimited(channel: ByteReadChannel, limit: Long): ByteArray {
    val bytes = channel.readBuffer(limit + 1).readByteArray()

    if (bytes.size > limit)
        throw tooLargeFile(limit)

    return bytes
}

private inline fun <reified E : Enum<E>> parseEnum(name: String, raw: String): E = try {
    studioJson.decodeFromString<E>(JsonPrimitive(raw).toString())
} catch (_: Exception) {
    throw badRequest("The \"$name\" parameter is not valid: \"${raw.take(40)}\".")
}

private fun dependentsDetails(dependents: List<Dependent>): JsonObject = buildJsonObject {
    put("dependents", studioJson.encodeToJsonElement(ListSerializer(Dependent.serializer()), dependents))
}

/** The "file" part of an upload with the name it came with, and the text of its "meta" field. */
private data class UploadedFile(
    val bytes: ByteArray,
    val fileName: String?,
    val meta: String?
) {

    override fun equals(other: Any?): Boolean {
        if (this === other)
            return true

        if (other !is UploadedFile)
            return false

        return bytes.contentEquals(other.bytes) && fileName == other.fileName && meta == other.meta
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + (fileName?.hashCode() ?: 0)
        result = 31 * result + (meta?.hashCode() ?: 0)
        return result
    }
}

private suspend fun ApplicationCall.receiveUpload(): UploadedFile {
    if (!request.contentType().match(ContentType.MultiPart.FormData))
        throw badRequest("An upload is a multipart/form-data request with a \"file\" part and a \"meta\" field.")

    var bytes: ByteArray? = null
    var fileName: String? = null
    var meta: String? = null

    try {
        receiveMultipart(formFieldLimit = PART_LIMIT).forEachPart { part ->
            try {
                when (part) {
                    is PartData.FileItem if part.name == "file" && bytes == null -> {
                        fileName = part.originalFileName
                        bytes = readLimited(part.provider(), MAX_UPLOAD_BYTES)
                    }

                    is PartData.FormItem if part.name == "meta" -> meta = part.value
                    else -> {}
                }
            } finally {
                part.release()
            }
        }
    } catch (e: IOException) {
        if (e.message?.contains("exceeds limit") == true)
            throw tooLarge("That upload is too large.")

        throw e
    }

    if ((meta?.length ?: 0) > MAX_JSON_BODY_BYTES)
        throw tooLarge("The \"meta\" field is larger than 2 MB.")

    val file = bytes ?: throw badRequest("The upload has no \"file\" part.")

    return UploadedFile(file, fileName, meta)
}

/** Asset endpoints. */
fun Route.assetRoutes(app: StudioApp) {
    val acceptance = AssetAcceptance(
        assets = app.assets,
        campaigns = app.campaigns,
        renderContexts = app.renderContexts,
        hooks = app.hooks,
        locks = app.workspace
    )

    route("/assets") {
        get {
            val params = call.request.queryParameters
            val brandId = requireSlug("brandId", params["brandId"])
            val limit = params["limit"]?.let { raw ->
                val page = raw.toIntOrNull()?.takeIf { it in 1..MAX_ASSET_PAGE }
                page ?: throw badRequest("The \"limit\" parameter must be 1 to $MAX_ASSET_PAGE.")
            } ?: DEFAULT_ASSET_PAGE

            val status = when (val raw = params["status"]) {
                null -> AssetStatus.ACTIVE
                "all" -> null
                else -> parseEnum<AssetStatus>("status", raw)
            }

            val query = AssetQuery(
                brandId = brandId,
                campaignId = params["campaignId"]?.let { requireSlug("campaignId", it) },
                productId = params["productId"]?.let { requireSlug("productId", it) },
                kind = params["kind"]?.let { parseEnum<AssetKind>("kind", it) },
                status = status,
                q = params["q"]?.take(200),
                sort = when (val raw = params["sort"]) {
                    null, "newest" -> AssetSort.NEWEST
                    "name" -> AssetSort.NAME
                    else -> throw badRequest(
                        "The \"sort\" parameter must be newest or name, but is \"${raw.take(20)}\"."
                    )
                },
                cursor = params["cursor"],
                limit = limit
            )

            call.respond(app.assets.query(query))
        }

        post {
            val (bytes, fileName, metaText) = call.receiveUpload()
            val image = withContext(Dispatchers.IO) { inspectImage(bytes) }
            val metaJson = metaText ?: throw badRequest("The upload has no \"meta\" field.")
            val meta = decodeBody<AssetUploadMeta>(metaJson)

            val display = displayName(fileName)
            val givenName = meta.name?.takeIf { it.isNotBlank() } ?: display.substringBeforeLast('.', display)
            val draft = AssetDraft(
                name = cleanName(givenName),
                kind = meta.kind,
                brandId = requireSlug("brandId", meta.brandId),
                campaignId = meta.campaignId?.let { requireSlug("campaignId", it) },
                productId = meta.productId?.let { requireSlug("productId", it) },
                tags = cleanTags(meta.tags),
                description = cleanDescription(meta.description),
                fileName = display
            )
            val asset = withContext(Dispatchers.IO) {
                val provenance = Provenance(origin = AssetOrigin.UPLOADED, createdAt = nowIso())
                app.assets.create(draft, image, provenance)
            }

            call.respond(HttpStatusCode.Created, asset)
        }

        route("/{assetId}") {
            get { call.respond(app.assets.require(call.assetId())) }

            patch {
                val id = call.assetId()
                val patch = call.receiveBody<AssetPatch>()
                val updated = app.assets.modify(id) { asset ->
                    asset.copy(
                        name = patch.name?.let { cleanName(it) } ?: asset.name,
                        kind = patch.kind ?: asset.kind,
                        tags = patch.tags?.let { cleanTags(it) } ?: asset.tags,
                        description = patch.description?.let { cleanDescription(it) } ?: asset.description,
                        productId = when (val value = patch.productId) {
                            null -> asset.productId
                            "" -> null
                            else -> requireSlug("productId", value)
                        },
                        campaignId = when (val value = patch.campaignId) {
                            null -> asset.campaignId
                            "" -> null
                            else -> requireSlug("campaignId", value)
                        }
                    )
                }

                call.respond(updated)
            }

            delete {
                val asset = app.assets.require(call.assetId())
                val dependents = app.assetUsage.dependents(asset.id)

                if (dependents.isNotEmpty())
                    throw conflict(
                        "asset_in_use",
                        "This asset is used by ${dependents.size} thing(s) and cannot be deleted.",
                        dependentsDetails(dependents)
                    )

                app.assets.delete(asset.id)
                call.respond(HttpStatusCode.NoContent)
            }

            get("/thumbnail") {
                val asset = app.assets.require(call.assetId())
                // The asset store makes a missing thumbnail once, however many requests ask at the same time, and
                // answers with its bytes.
                val bytes = withContext(Dispatchers.IO) { app.assets.thumbnailBytes(asset) }

                call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
                call.respondBytes(bytes, ContentType.Image.JPEG)
            }

            get("/original") {
                val asset = app.assets.require(call.assetId())
                val extension = "." + extensionOf(asset.file.mediaType)
                val fileName = asset.file.name.let { if (it.lowercase().endsWith(extension)) it else it + extension }

                call.attachment(fileName)
                call.respondBytes(app.assets.readOriginal(asset), ContentType.parse(asset.file.mediaType))
            }

            post("/duplicate") {
                val source = app.assets.require(call.assetId())
                val image = withContext(Dispatchers.IO) { inspectImage(app.assets.readOriginal(source)) }
                val draft = AssetDraft(
                    name = (source.name + " copy").take(MAX_ASSET_NAME),
                    kind = source.kind,
                    brandId = source.brandId,
                    campaignId = source.campaignId,
                    productId = source.productId,
                    tags = source.tags,
                    description = source.description,
                    fileName = source.file.name
                )
                val provenance = Provenance(
                    origin = AssetOrigin.DERIVED,
                    derivedFrom = listOf(source.id),
                    note = "Duplicate of \"${source.name}\".",
                    createdAt = nowIso()
                )
                val duplicate = withContext(Dispatchers.IO) { app.assets.create(draft, image, provenance) }

                call.respond(HttpStatusCode.Created, duplicate)
            }

            get("/usage") {
                val asset = app.assets.require(call.assetId())

                call.respond(app.assetUsage.dependents(asset.id))
            }

            post("/accept") {
                val id = call.assetId()
                val request = call.receiveBodyOr { AcceptAssetRequest() }

                call.respond(acceptance.accept(id, request))
            }

            post("/reject") {
                call.respond(app.assets.modify(call.assetId()) { it.copy(status = AssetStatus.REJECTED) })
            }
        }
    }
}
