package io.github.clacy44.creative.studio.asset.routes

import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.render.color.resolveColor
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
import io.github.clacy44.creative.studio.asset.image.MAX_UPLOAD_BYTES
import io.github.clacy44.creative.studio.asset.image.displayName
import io.github.clacy44.creative.studio.asset.image.extensionOf
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AcceptAssetRequest
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.asset.model.Asset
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
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.render.encodePng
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
import java.awt.Color
import java.awt.image.BufferedImage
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

/**
 * 400 unless [asset] can be what [role] says: a cut-out for the product, a picture of a place for the backdrop; any
 * picture can be the hero.
 */
private fun requireFitsRole(role: AcceptRole, asset: Asset) {
    when (role) {
        AcceptRole.HERO -> {}
        AcceptRole.PRODUCT -> if (asset.kind != AssetKind.CUTOUT || asset.cutout == null) {
            throw badRequest(
                "Only a picture the studio cut out can be the product. Choose Remove background on it first."
            )
        }
        AcceptRole.BACKDROP -> if (asset.kind !in backdropKinds) {
            throw badRequest("Only a background, hero, lifestyle or packshot picture can be the backdrop.")
        }
    }
}

private val backdropKinds = setOf(AssetKind.BACKGROUND, AssetKind.HERO, AssetKind.LIFESTYLE, AssetKind.PACKSHOT)

/**
 * A 64 x 64 picture of the brand's surface color, filed as a background of [product]: what the product stands on until
 * a person chooses a backdrop.
 */
private suspend fun plainBackdrop(app: StudioApp, campaign: Campaign, product: Product, cutout: Asset): Asset {
    val color = resolveColor("brand:surface", app.renderContexts.forBrand(campaign.brandId).tokens)
    val image = BufferedImage(PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color(color.red, color.green, color.blue)
    g.fillRect(0, 0, PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE)
    g.dispose()
    val hex = "#%02X%02X%02X".format(color.red, color.green, color.blue)
    val draft = AssetDraft(
        name = "${product.name} plain backdrop".take(MAX_ASSET_NAME),
        kind = AssetKind.BACKGROUND,
        brandId = campaign.brandId,
        campaignId = campaign.id,
        productId = product.id,
        fileName = "plain-backdrop.png"
    )
    val provenance = Provenance(
        origin = AssetOrigin.DERIVED,
        derivedFrom = listOf(cutout.id),
        note = "A plain backdrop in $hex, made when the product was first shown alone.",
        createdAt = nowIso()
    )
    return app.assets.create(draft, inspectImage(encodePng(image)), provenance)
}

private const val PLAIN_BACKDROP_SIDE = 64

private fun cleanName(raw: String): String {
    val name = raw.filterNot { Character.isISOControl(it) }.trim()
    if (name.isEmpty()) throw badRequest("A name must not be blank.")
    if (name.length > MAX_ASSET_NAME) throw badRequest("A name is at most $MAX_ASSET_NAME characters.")
    return name
}

private fun cleanTags(tags: List<String>): List<String> {
    val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (cleaned.size > MAX_TAGS) throw badRequest("An asset has at most $MAX_TAGS tags.")
    if (cleaned.any { it.length > MAX_TAG_LENGTH }) throw badRequest("A tag is at most $MAX_TAG_LENGTH characters.")
    return cleaned
}

private fun cleanDescription(text: String): String {
    if (text.length > MAX_DESCRIPTION) throw badRequest("A description is at most $MAX_DESCRIPTION characters.")
    return text.trim()
}

/** Reads a part's bytes, giving up with 413 as soon as more than the limit has been seen. */
internal suspend fun readLimited(channel: ByteReadChannel, limit: Long): ByteArray {
    val bytes = channel.readBuffer(limit + 1).readByteArray()
    if (bytes.size > limit) throw tooLarge("That file is larger than ${limit / (1024 * 1024)} MB.")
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
)

private suspend fun ApplicationCall.receiveUpload(): UploadedFile {
    if (!request.contentType().match(ContentType.MultiPart.FormData)) throw badRequest(
        "An upload is a multipart/form-data request with a \"file\" part and a \"meta\" field."
    )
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
        if (e.message?.contains("exceeds limit") == true) throw tooLarge("That upload is too large.")
        throw e
    }
    if ((meta?.length ?: 0) > MAX_JSON_BODY_BYTES) throw tooLarge("The \"meta\" field is larger than 2 MB.")
    val file = bytes ?: throw badRequest("The upload has no \"file\" part.")

    return UploadedFile(file, fileName, meta)
}

/** G.2 asset endpoints. */
fun Route.assetRoutes(app: StudioApp) {
    route("/assets") {
        get {
            val params = call.request.queryParameters
            val brandId = requireSlug("brandId", params["brandId"])
            val limit = params["limit"]?.let { it.toIntOrNull()?.takeIf { n -> n in 1..MAX_ASSET_PAGE } ?: throw badRequest("The \"limit\" parameter must be 1 to $MAX_ASSET_PAGE.") } ?: DEFAULT_ASSET_PAGE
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
            val meta = decodeBody<AssetUploadMeta>(metaText ?: throw badRequest("The upload has no \"meta\" field."))
            val display = displayName(fileName)
            val draft = AssetDraft(
                name = cleanName(meta.name?.takeIf { it.isNotBlank() } ?: display.substringBeforeLast('.', display)),
                kind = meta.kind,
                brandId = requireSlug("brandId", meta.brandId),
                campaignId = meta.campaignId?.let { requireSlug("campaignId", it) },
                productId = meta.productId?.let { requireSlug("productId", it) },
                tags = cleanTags(meta.tags),
                description = cleanDescription(meta.description),
                fileName = display
            )
            val asset = withContext(Dispatchers.IO) {
                app.assets.create(draft, image, Provenance(origin = AssetOrigin.UPLOADED, createdAt = nowIso()))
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
                        productId = when (val value = patch.productId) { null -> asset.productId; "" -> null; else -> requireSlug("productId", value) },
                        campaignId = when (val value = patch.campaignId) { null -> asset.campaignId; "" -> null; else -> requireSlug("campaignId", value) }
                    )
                }
                call.respond(updated)
            }

            delete {
                val asset = app.assets.require(call.assetId())
                val dependents = app.assetUsage.dependents(asset.id)
                if (dependents.isNotEmpty()) {
                    throw conflict(
                        "asset_in_use",
                        "This asset is used by ${dependents.size} thing(s) and cannot be deleted.",
                        dependentsDetails(dependents)
                    )
                }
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
                call.attachment(asset.file.name.let { if (it.lowercase().endsWith(extension)) it else it + extension })
                call.respondBytes(app.assets.readOriginal(asset), ContentType.parse(asset.file.mediaType))
            }

            post("/duplicate") {
                val source = app.assets.require(call.assetId())
                val image = withContext(Dispatchers.IO) { inspectImage(app.assets.readOriginal(source)) }
                val draft = AssetDraft(
                    name = (source.name + " copy").take(MAX_ASSET_NAME), kind = source.kind, brandId = source.brandId, campaignId = source.campaignId,
                    productId = source.productId, tags = source.tags, description = source.description, fileName = source.file.name
                )
                val provenance = Provenance(origin = AssetOrigin.DERIVED, derivedFrom = listOf(source.id), note = "Duplicate of \"${source.name}\".", createdAt = nowIso())
                call.respond(HttpStatusCode.Created, withContext(Dispatchers.IO) { app.assets.create(draft, image, provenance) })
            }

            get("/usage") {
                val asset = app.assets.require(call.assetId())
                call.respond(app.assetUsage.dependents(asset.id))
            }

            post("/accept") {
                val id = call.assetId()
                val request = call.receiveBodyOr { AcceptAssetRequest() }
                val asset = app.assets.require(id)
                if (request.useAsHeroFor != null && (request.useAs != null || request.forProduct != null)) {
                    throw badRequest("Send \"useAsHeroFor\", or \"useAs\" with \"forProduct\", not both.")
                }
                val role = if (request.useAsHeroFor != null) AcceptRole.HERO else request.useAs
                val named = request.useAsHeroFor ?: request.forProduct
                if ((role == null) != (named == null)) throw badRequest(
                    "\"useAs\" and \"forProduct\" go together: say what the picture is and which product it is for."
                )
                if (role == null) {
                    call.respond(app.assets.modify(id) { it.copy(status = AssetStatus.ACTIVE) })
                    return@post
                }
                val productId = requireSlug(if (request.useAsHeroFor != null) "useAsHeroFor" else "forProduct", named)
                requireFitsRole(role, asset)
                val campaignId = requireSlug("campaignId", request.campaignId ?: asset.campaignId)
                var before: Campaign? = null
                val saved = app.workspace.withCampaignLock(campaignId) {
                    val campaign = app.campaigns.require(campaignId)
                    if (campaign.brandId != asset.brandId) throw badRequest("The asset belongs to another brand kit than the campaign.")
                    val product = campaign.brief.products.firstOrNull { it.id == productId } ?: throw badRequest("There is no product \"$productId\" in this campaign.")
                    before = campaign
                    val current = campaign.media[productId] ?: ProductMedia()
                    // The product alone and its backdrop are set together, in one save: a creative is split only when
                    // it has both.
                    var plain: Asset? = null
                    val chosen = when (role) {
                        // One photograph again: a hero picture holds the product in its scene, so the two layers of a
                        // split product are cleared in the same save.
                        AcceptRole.HERO -> current.copy(
                            heroAssetId = asset.id,
                            productAssetId = null,
                            backdropAssetId = null
                        )
                        AcceptRole.PRODUCT -> {
                            val backdrop = current.backdropAssetId?.takeIf { app.assets.get(it) != null }
                                ?: withContext(Dispatchers.IO) { plainBackdrop(app, campaign, product, asset) }.also { plain = it }.id
                            current.copy(productAssetId = asset.id, backdropAssetId = backdrop)
                        }
                        AcceptRole.BACKDROP -> {
                            if (current.productAssetId == null) throw conflict(
                                "not_separate",
                                "This product is one photograph. Separate it into a product and a backdrop first."
                            )
                            current.copy(backdropAssetId = asset.id)
                        }
                    }
                    try {
                        campaign.copy(
                            media = campaign.media + (productId to chosen),
                            revision = campaign.revision + 1,
                            updatedAt = nowIso()
                        ).also { app.campaigns.write(it) }
                    } catch (e: Exception) {
                        plain?.let { app.assets.delete(it.id) }
                        throw e
                    }
                }
                app.hooks.campaignSaved(before, saved)
                call.respond(app.assets.modify(id) { it.copy(status = AssetStatus.ACTIVE) })
            }

            post("/reject") {
                call.respond(app.assets.modify(call.assetId()) { it.copy(status = AssetStatus.REJECTED) })
            }
        }
    }
}
