package io.github.clacy44.creative.studio.brand.routes

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.brandLockName
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.requireAssetId
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.brand.checkedBrand
import io.github.clacy44.creative.studio.brand.impactOf
import io.github.clacy44.creative.studio.brand.lookOf
import io.github.clacy44.creative.studio.brand.model.BrandInput
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.BrandSaveCheck
import io.github.clacy44.creative.studio.brand.model.BrandView
import io.github.clacy44.creative.studio.brand.model.CreateBrandRequest
import io.github.clacy44.creative.studio.brand.model.PaletteSuggestion
import io.github.clacy44.creative.studio.brand.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.planSave
import io.github.clacy44.creative.studio.brand.saveBrand
import io.github.clacy44.creative.studio.brand.store.newInstance
import io.github.clacy44.creative.studio.brand.store.suggestPalette
import io.github.clacy44.creative.studio.brand.unchanged
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import java.awt.Color
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Brand.toInput() = BrandInput(
    name,
    textColor,
    accentColor,
    imageStyle,
    promptTemplate,
    prohibitedWords,
    prohibitedWordsByLocale,
    colors,
    typography,
    template,
    formats,
    adCopy
)

private fun hex(color: Color) = "#%02X%02X%02X".format(color.red, color.green, color.blue)

/** The brand as the editor shows it: its fields, its kit data, the colors after derivation and the two typefaces. */
suspend fun brandView(app: StudioApp, id: String): BrandView {
    // The content and the revision are read as one saved pair (their bytes, under the pair lock); the kit is parsed and
    // its logo decoded after the lock is released, through the decode gate, from the text that was read.
    val stored = app.brands.readPair(id) ?: throw notFound("There is no brand kit $id.")
    val meta = stored.meta
    val text = stored.brandText ?: throw notFound("There is no brand kit $id.")
    val brand = app.brands.parseBrand(text)
    val kit = try {
        app.brands.loadKit(id, text)
    } catch (e: InvalidInputException) {
        // A read that overlapped the kit's delete finds its files gone: the kit is not there, which is a plain 404.
        if (!app.brands.exists(id)) throw notFound("There is no brand kit $id.")
        throw invalid("The brand kit \"$id\" cannot be loaded.", e.problems)
    }
    val tokens = app.tokensFor(kit, meta.seal)

    return BrandView(
        id = id,
        brand = brand.toInput(),
        meta = meta,
        tokens = tokens.colors.mapValues { hex(it.value) },
        display = tokens.display,
        text = tokens.text
    )
}

/** A logo variant as a key of a problem: "primary", "secondary", "mark", "light" or "dark". */
internal fun LogoVariant.key() = name.lowercase()

/** What a kit says about how its creatives look: the two colors it always has, its palette and its typography. */
internal data class BrandLook(
    val textColor: String,
    val accentColor: String,
    val colors: BrandColors?,
    val typography: Typography?
)

/** G.2 brand endpoints. */
fun Route.brandRoutes(app: StudioApp) {
    route("/brands") {
        get { call.respond(app.brands.ids().map { brandView(app, it) }) }

        post {
            val request = call.receiveBody<CreateBrandRequest>()
            val id = requireSlug("id", request.id)

            val now = nowIso()
            val meta = request.meta.copy(
                id = id,
                name = request.meta.name.ifBlank { request.brand.name },
                revision = 0,
                sealRevision = 0,
                instance = newInstance(),
                createdAt = now,
                updatedAt = now
            )

            app.workspace.withCampaignLock(brandLockName(id)) {
                if (app.brands.exists(id) || Files.exists(app.brands.dir(id))) {
                    throw conflict("conflict", "A brand kit with the id \"$id\" already exists.")
                }

                withContext(Dispatchers.IO) {
                    saveBrand(
                        app = app,
                        id = id,
                        input = request.brand,
                        meta = meta,
                        create = true
                    )
                }
            }

            app.hooks.brandSaved(null, meta)
            call.respond(HttpStatusCode.Created, brandView(app, id))
        }

        route("/{brandId}") {
            get { call.respond(brandView(app, call.slug("brandId"))) }

            put {
                val id = call.slug("brandId")
                val request = call.receiveBody<UpdateBrandRequest>()
                var before: BrandKitMeta? = null
                var storedCopy: Map<String, AdCopy>? = null
                var storedLook: BrandLook? = null

                val saved = app.workspace.withCampaignLock(brandLockName(id)) {
                    val plan = planSave(app, id, request)
                    before = plan.current

                    // A save that changes nothing writes nothing: every save moves the revision, and a save that
                    // changes what drawing or review reads also moves the seal, which takes away every approval and
                    // review of the brand, so a kit sent back as it was read must not do that (documents follow the
                    // same rule).
                    val identical = withContext(Dispatchers.IO) {
                        unchanged(
                            app = app,
                            id = id,
                            input = request.brand,
                            meta = plan.meta,
                            current = plan.current
                        )
                    }
                    if (identical) return@withCampaignLock null

                    storedCopy = plan.stored?.adCopy
                    storedLook = plan.stored?.let(::lookOf)
                    withContext(Dispatchers.IO) {
                        saveBrand(
                            app = app,
                            id = id,
                            input = request.brand,
                            meta = plan.meta,
                            create = false
                        )
                    }

                    plan.meta
                }

                if (saved != null) {
                    app.hooks.brandSaved(before, saved)

                    // The brand's default button text and legal line are drawn into creatives that have none of their
                    // own (they are built in).
                    if (storedCopy != request.brand.adCopy) app.hooks.brandCopyChanged(id)

                    // Colors are kept in a creative as references and follow by themselves, but what a creative draws
                    // with them and with the faces (weights, widths, the accent that stands out) is chosen when it is
                    // built.
                    if (storedLook != lookOf(request.brand)) app.hooks.brandLookChanged(id)
                }

                call.respond(brandView(app, id))
            }

            // What a save would do, asked before it is made: the same checks as the PUT, nothing written, no hook, no
            // propagation.
            post("/save-check") {
                val id = call.slug("brandId")
                val request = call.receiveBody<UpdateBrandRequest>()

                val check = app.workspace.withCampaignLock(brandLockName(id)) {
                    val plan = planSave(app, id, request)
                    val identical = withContext(Dispatchers.IO) {
                        unchanged(
                            app = app,
                            id = id,
                            input = request.brand,
                            meta = plan.meta,
                            current = plan.current
                        )
                    }
                    if (identical) return@withCampaignLock BrandSaveCheck(resets = false, campaigns = emptyList())

                    withContext(Dispatchers.IO) {
                        checkedBrand(
                            app = app,
                            id = id,
                            input = request.brand,
                            meta = plan.meta,
                            write = false
                        )
                    }

                    BrandSaveCheck(
                        resets = plan.resets,
                        campaigns = if (plan.resets) impactOf(app, id) else emptyList()
                    )
                }

                call.respond(check)
            }

            delete {
                val id = call.slug("brandId")
                app.workspace.withCampaignLock(brandLockName(id)) {
                    if (!app.brands.exists(id)) throw notFound("There is no brand kit $id.")

                    val users = app.campaigns.all().filter { it.brandId == id }
                    if (users.isNotEmpty()) {
                        throw conflict(
                            "brand_in_use",
                            "This brand kit is used by: ${users.joinToString { it.name }}.",
                            detailsOf("campaignIds", users.map { it.id })
                        )
                    }

                    app.brands.delete(id)
                }

                call.respond(HttpStatusCode.NoContent)
            }

            get("/palette-suggestion") {
                val id = call.slug("brandId")
                if (!app.brands.exists(id)) throw notFound("There is no brand kit $id.")

                val assetId = requireAssetId(call.request.queryParameters["assetId"])
                val asset = app.assets.require(assetId)
                val colors = withContext(Dispatchers.IO) {
                    suggestPalette(ImageGate.decoding { ImageIO.read(app.assets.originalPath(asset).toFile()) })
                }
                if (colors.isEmpty()) {
                    throw invalid(
                        "That picture has no opaque pixels to take colors from.",
                        listOf("the picture is fully transparent")
                    )
                }

                call.respond(PaletteSuggestion(colors, "k-means on opaque pixels"))
            }
        }
    }
}
