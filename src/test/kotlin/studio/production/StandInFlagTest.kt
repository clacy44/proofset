package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

/**
 * F2: the stand-in flag travels to every asset the server derives from a stand-in, and to an upload of the same bytes.
 */
class StandInFlagTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val product = "citrus-sparkling-water"
    private val key = DocKey(product, "social-square", "en")

    @Test
    fun `a duplicate of a stand-in, the same bytes uploaded again and a picture generated from one as a reference are stand-ins, and an ordinary upload is not`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(media = c.media - product))
        val job = app.awaitJob(
            client.postJson(
                "/api/campaigns/$summer/produce",
                "{\"productIds\":[\"$product\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"
            ).bodyAsText().obj().str("jobId")
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val stand = app.assets.get(app.campaigns.require(summer).media.getValue(product).heroAssetId!!)!!
        assertTrue(stand.provenance.placeholder, "the control: the stand-in is flagged")

        // The routes the server has that make an asset from another: a duplicate, and an upload (same bytes), and a
        // generated picture whose reference is the stand-in.
        val duplicate = studioJson.decodeFromString<Asset>(
            client.post("/api/assets/${stand.id}/duplicate").bodyAsText()
        )
        val again = client.upload(app.assets.readOriginal(stand), "stand-in.png", uploadMeta(brandId = c.brandId))
        assertEquals(HttpStatusCode.Created, again.status, again.bodyAsText())
        val reuploaded = studioJson.decodeFromString<Asset>(again.bodyAsText())
        val generated = app.assets.create(
            AssetDraft("Generated from a stand-in", AssetKind.HERO, c.brandId, fileName = "generated.png"),
            inspectImage(pngBytes(64, 64, 0x225588)),
            Provenance(
                origin = AssetOrigin.GENERATED,
                derivedFrom = listOf(stand.id),
                provider = "gemini",
                createdAt = nowIso()
            )
        )
        // And two that are ordinary: another picture, and a duplicate of it.
        val ordinary = studioJson.decodeFromString<Asset>(
            client.upload(pngBytes(48, 48, 0xAA5522), "plain.png", uploadMeta(brandId = c.brandId)).bodyAsText()
        )
        val ordinaryCopy = studioJson.decodeFromString<Asset>(
            client.post("/api/assets/${ordinary.id}/duplicate").bodyAsText()
        )

        for ((name, asset) in listOf("a duplicate" to duplicate, "the same bytes uploaded again" to reuploaded, "a picture generated from it" to generated)) {
            assertTrue(app.assets.get(asset.id)!!.provenance.placeholder, "$name is flagged")
            // The review decides from the flag: the creative that uses it is blocked, and cannot be approved.
            app.campaigns.write(app.campaigns.require(summer).let { it.copy(media = it.media + (product to it.media.getValue(product).copy(heroAssetId = asset.id))) })
            assertEquals(HttpStatusCode.OK, client.build(summer, listOf("$product/social-square/en"), mode = "rebuild").status)
            val path = "/api/campaigns/$summer/documents/$product/social-square/en"
            val review = client.postJson("$path/review", "{}").bodyAsText().obj()
            val outcomes = review.getValue("outcomes").jsonArray.map { it.jsonObject }
            assertEquals(
                "blocking",
                outcomes.single { it.str("check") == "placeholder_image" }.str("status"),
                "$name: blocking in review"
            )
            val revision = app.documents.revision(summer, key)!!
            assertError(
                client.postJson("$path/approval", "{\"revision\":$revision}"),
                HttpStatusCode.Conflict,
                "blocking_issues"
            )
        }
        for ((name, asset) in listOf("an ordinary upload" to ordinary, "a duplicate of an ordinary picture" to ordinaryCopy)) {
            assertFalse(app.assets.get(asset.id)!!.provenance.placeholder, "$name is not flagged")
        }
    }
}
