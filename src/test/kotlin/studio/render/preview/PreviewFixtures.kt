package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.workspace.nowIso
import io.github.clacy44.creative.studio.design.layout.recordedPlan
import java.awt.Color
import java.awt.image.BufferedImage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The seeded product that is shown as a product and a backdrop. */
const val CAKE = "hot-cake-mix"

private const val CUT_WIDTH = 392
private const val CUT_HEIGHT = 707

/** The cut-out as the studio would keep it: its own size, transparent around a dark body. */
fun cutoutPicture(): ByteArray {
    val image = BufferedImage(CUT_WIDTH, CUT_HEIGHT, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.color = Color(0xCC2244)
    graphics.fillRect(8, 8, CUT_WIDTH - 16, CUT_HEIGHT - 16)
    graphics.dispose()

    return encodePng(image)
}

/** Where the cut-out of [cutoutPicture] stood in the picture it was cut from. */
val cutoutFacts = CutoutFacts(canvasWidth = 1254, canvasHeight = 1254, x = 430, y = 363)

/**
 * A picture the studio made and nobody has accepted yet, filed for the seeded product: status candidate, a solid
 * color of its own so that it can be told apart where it is drawn.
 */
fun StudioApp.addCandidate(
    name: String,
    kind: AssetKind,
    brandId: String = "migasol",
    rgb: Int = 0x2244CC
): Asset {
    val isCutout = kind == AssetKind.CUTOUT
    val draft = AssetDraft(
        name = name,
        kind = kind,
        brandId = brandId,
        campaignId = GOLDEN,
        productId = CAKE,
        status = AssetStatus.CANDIDATE,
        fileName = "$name.png",
        cutout = if (isCutout) cutoutFacts else null
    )
    val bytes = if (isCutout) cutoutPicture() else pngBytes(900, 900, rgb)

    return assets.create(draft, inspectImage(bytes), Provenance(origin = AssetOrigin.DERIVED, createdAt = nowIso()))
}

/**
 * The plan of a recorded answer with two panels in its tall shape, named [name]; the second panel is drawn over the
 * picture when [overPicture] and drawn in [color], so plans that differ in either draw the tall creative differently.
 */
fun panelPlan(name: String, overPicture: Boolean, color: String = "primary"): String {
    val plan = recordedPlan("good-arch-and-sun")
    val layouts = plan.getValue("layouts").jsonObject
    val tall = layouts.getValue("tall").jsonObject
    val panels = buildJsonArray {
        add(tall.getValue("panels").jsonArray.first())
        add(
            buildJsonObject {
                put("shape", "ellipse")
                put("area", buildJsonObject { put("x", 8); put("y", 9); put("w", 3); put("h", 2) })
                put("color", color)
                put("opacity", 100)
                put("overPicture", overPicture)
            }
        )
    }
    val changedTall = JsonObject(tall + ("panels" to panels))

    return JsonObject(plan + ("name" to JsonPrimitive(name)) + ("layouts" to JsonObject(layouts + ("tall" to changedTall)))).toString()
}
