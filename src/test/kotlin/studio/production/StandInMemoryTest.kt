package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

/**
 * R5-2: a stand-in is known by its bytes for the life of the workspace, and an older workspace is brought to that rule
 * when it is opened.
 */
class StandInMemoryTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val product = "citrus-sparkling-water"
    private val key = DocKey(product, "social-square", "en")

    @Test
    fun `the only flagged copy deleted, the same bytes uploaded again are flagged, block the review, and cannot be approved`() = testApplication {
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
        val bytes = app.assets.readOriginal(stand)

        // The only flagged copy goes (nothing uses it any more; the store does what the route would after that).
        app.campaigns.write(app.campaigns.require(summer).let { it.copy(media = it.media - product) })
        app.assets.delete(stand.id)
        assertTrue(app.assets.all().none { it.provenance.placeholder }, "no flagged asset is left in the library")

        val sent = client.upload(bytes, "stand-in.png", uploadMeta(brandId = c.brandId))
        assertEquals(HttpStatusCode.Created, sent.status, sent.bodyAsText())
        val again = studioJson.decodeFromString<Asset>(sent.bodyAsText())
        assertTrue(app.assets.get(again.id)!!.provenance.placeholder, "the same bytes are a stand-in again")
        // Another picture is not.
        val other = studioJson.decodeFromString<Asset>(
            client.upload(pngBytes(48, 48, 0x772244), "plain.png", uploadMeta(brandId = c.brandId)).bodyAsText()
        )
        assertFalse(app.assets.get(other.id)!!.provenance.placeholder)

        app.campaigns.write(
            app.campaigns.require(summer).let {
                it.copy(media = it.media + (product to (it.media[product] ?: ProductMedia()).copy(heroAssetId = again.id)))
            }
        )
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf("$product/social-square/en"), mode = "rebuild").status)
        val path = "/api/campaigns/$summer/documents/$product/social-square/en"
        val outcomes = client.postJson("$path/review", "{}").bodyAsText().obj().getValue("outcomes").jsonArray.map { it.jsonObject }
        assertEquals(
            "blocking",
            outcomes.single { it.str("check") == "placeholder_image" }.str("status"),
            "blocking in review"
        )
        val revision = app.documents.revision(summer, key)!!
        assertError(
            client.postJson("$path/approval", "{\"revision\":$revision}"),
            HttpStatusCode.Conflict,
            "blocking_issues"
        )
    }

    private fun draft(name: String, kind: AssetKind = AssetKind.HERO) = AssetDraft(
        name,
        kind,
        "larkwell",
        fileName = "$name.png"
    )

    private fun made(
        origin: AssetOrigin = AssetOrigin.UPLOADED,
        derivedFrom: List<String> = emptyList(),
        placeholder: Boolean = false
    ) =
        Provenance(origin = origin, derivedFrom = derivedFrom, placeholder = placeholder, createdAt = nowIso())

    @Test
    fun `a workspace in the old state, an unflagged duplicate beside a flagged original and a copy made from it, opens with both flagged`() {
        val app = realApp(dir)
        val bytes = pngBytes(60, 40, 0x118899)
        // The old state: the duplicate was made before the original was a stand-in, as an earlier build left it (no
        // memory, no flag).
        val duplicate = app.assets.create(draft("duplicate"), inspectImage(bytes), made())
        val madeFromDuplicate = app.assets.create(
            draft("made from the duplicate"),
            inspectImage(pngBytes(30, 30, 0x884411)),
            made(AssetOrigin.DERIVED, listOf(duplicate.id))
        )
        val original = app.assets.create(
            draft("original"),
            inspectImage(bytes),
            made(AssetOrigin.GENERATED, placeholder = true)
        )
        val ordinary = app.assets.create(draft("ordinary"), inspectImage(pngBytes(31, 31, 0x445566)), made())
        assertFalse(
            app.assets.get(duplicate.id)!!.provenance.placeholder,
            "the control: an unflagged duplicate stands beside a flagged original"
        )
        assertTrue(app.assets.get(original.id)!!.provenance.placeholder)
        Files.deleteIfExists(app.workspace.resolve("assets", "standins.json")) // an earlier build kept no memory

        val opened = realApp(dir)
        assertTrue(
            opened.assets.get(duplicate.id)!!.provenance.placeholder,
            "the duplicate is flagged when the workspace is opened"
        )
        assertTrue(
            opened.assets.get(madeFromDuplicate.id)!!.provenance.placeholder,
            "and so is what was made from the duplicate"
        )
        assertTrue(opened.assets.get(duplicate.id)!!.provenance.note.orEmpty().contains("stand-in"))
        assertFalse(opened.assets.get(ordinary.id)!!.provenance.placeholder, "an ordinary picture is left as it is")
        assertEquals(duplicate.updatedAt, opened.assets.get(duplicate.id)!!.updatedAt, "a correction is not an edit")
        // On disk too, and the memory is kept: the same bytes are a stand-in once every flagged copy is gone.
        val onDisk = studioJson.decodeFromString<Asset>(
            Files.readString(opened.workspace.resolve("assets", duplicate.id, "asset.json"))
        )
        assertTrue(onDisk.provenance.placeholder)
        listOf(original.id, duplicate.id).forEach { opened.assets.delete(it) }
        val again = opened.assets.create(draft("again"), inspectImage(bytes), made())
        assertTrue(opened.assets.get(again.id)!!.provenance.placeholder)
    }

    @Test
    fun `a copy whose flagged original is gone and whose bytes were never remembered cannot be known, and a later start does not invent one`() {
        val app = realApp(dir)
        val bytes = pngBytes(50, 50, 0x336699)
        val copy = app.assets.create(draft("copy"), inspectImage(bytes), made())
        val original = app.assets.create(
            draft("original"),
            inspectImage(pngBytes(50, 50, 0x336699)),
            made(AssetOrigin.GENERATED, placeholder = true)
        )
        app.assets.delete(original.id) // the original is gone ...
        // ... and an earlier build kept nothing of it
        Files.deleteIfExists(app.workspace.resolve("assets", "standins.json"))
        val opened = realApp(dir)
        assertFalse(
            opened.assets.get(copy.id)!!.provenance.placeholder,
            "nothing in the workspace says this copy was a stand-in's"
        )
    }

    @Test
    fun `the hashes of the stand-ins are kept in a file, and a workspace that has the file remembers them without any asset`() {
        val app = realApp(dir)
        val bytes = pngBytes(44, 44, 0x992244)
        val original = app.assets.create(
            draft("original"),
            inspectImage(bytes),
            made(AssetOrigin.GENERATED, placeholder = true)
        )
        app.assets.delete(original.id)
        val opened = realApp(dir)
        assertTrue(opened.assets.all().none { it.provenance.placeholder })
        assertTrue(
            Files.readString(opened.workspace.resolve("assets", "standins.json")).contains(inspectImage(bytes).sha256)
        )
        val again = opened.assets.create(draft("again"), inspectImage(bytes), made())
        assertTrue(opened.assets.get(again.id)!!.provenance.placeholder, "remembered across a restart")
    }
}
