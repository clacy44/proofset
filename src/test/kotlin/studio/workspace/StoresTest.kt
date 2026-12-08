package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.template.LayoutFailure
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.store.suggestPalette
import io.github.clacy44.creative.studio.campaign.model.CampaignStatus
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.documentReferencing
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.store.Workspace
import io.github.clacy44.creative.studio.store.inspectImage
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

class StoresTest {
    @TempDir
    lateinit var dir: Path

    private fun ws() = Workspace(dir.resolve("workspace"))

    @Test
    fun `every enum is written in lower camel case`() {
        fun <T> wire(value: T, serializer: KSerializer<T>) = studioJson
            .encodeToString(serializer, value)
            .trim('"')
        assertEquals("inProduction", wire(CampaignStatus.IN_PRODUCTION, CampaignStatus.serializer()))
        assertEquals("generateHero", wire(JobKind.GENERATE_HERO, JobKind.serializer()))
        assertEquals("succeeded", wire(JobStatus.SUCCEEDED, JobStatus.serializer()))
        assertEquals("packshot", wire(AssetKind.PACKSHOT, AssetKind.serializer()))
        assertEquals("candidate", wire(AssetStatus.CANDIDATE, AssetStatus.serializer()))
        assertEquals("seeded", wire(AssetOrigin.SEEDED, AssetOrigin.serializer()))
        assertEquals("jpeg", wire(ExportFormat.JPEG, ExportFormat.serializer()))
        assertEquals(AssetKind.entries.size, AssetKind.entries.map { wire(it, AssetKind.serializer()) }.toSet().size)
        assertTrue(JobStatus.RUNNING.isActive && JobStatus.QUEUED.isActive)
        assertFalse(JobStatus.CANCELLED.isActive || JobStatus.SUCCEEDED.isActive || JobStatus.FAILED.isActive)
    }

    @Test
    fun `identifiers have the prefix and twelve characters, and differ`() {
        val ids = (1..200).map { newId("ast") }.toSet()
        assertEquals(200, ids.size)
        assertTrue(ids.all { it.matches(Regex("ast_[a-z0-9]{12}")) })
        assertTrue(newId("job").startsWith("job_"))
        assertTrue(nowIso().matches(Regex("\\d{4}-\\d{2}-\\d{2}T.*Z")))
    }

    @Test
    fun `a document store gives revision one on first save and plus one after, and checks a base revision`() {
        val store = DocumentStore(ws())
        val key = DocKey("alpha", "story", "es-MX")
        assertNull(store.revision("c", key))
        assertNull(store.read("c", key))
        assertFalse(store.exists("c", key))
        val first = store.write("c", key, documentReferencing("ast_aaaaaaaaaaaa"))
        assertEquals(1L, first.revision)
        assertEquals(1L, store.revision("c", key))
        val second = store.write("c", key, first, baseRevision = 1)
        assertEquals(2L, second.revision)
        val conflict = assertFailsWith<ApiException> { store.write("c", key, second, baseRevision = 1) }
        assertEquals(HttpStatusCode.Conflict, conflict.status)
        assertEquals("revision_conflict", conflict.code)
        assertEquals(2L, store.read("c", key)!!.revision)
        assertEquals(setOf("ast_aaaaaaaaaaaa"), store.assetRefs("c", key))
        assertEquals(listOf(key), store.keys("c"))
        assertEquals(emptyList(), store.keys("other"))
        store.delete("c", key)
        assertEquals(emptyList(), store.keys("c"))
    }

    @Test
    fun `documents and the keys they sit under round trip, and keys sort and parse`() {
        val store = DocumentStore(ws())
        val keys = listOf(
            DocKey("beta", "story", "en"),
            DocKey("alpha", "story", "es-MX"),
            DocKey("alpha", "social-square", "en")
        )
        keys.forEach { store.write("c", it, documentReferencing("ast_aaaaaaaaaaaa")) }
        assertEquals(keys.sortedBy { it.toString() }, store.keys("c"))
        assertEquals(DocKey("alpha", "story", "es-MX"), DocKey.parse("alpha/story/es-MX"))
        assertNull(DocKey.parse("alpha/story"))
        assertNull(DocKey.parse("alpha//en"))
        assertNull(DocKey.parse("a/b/c/d"))
        store.copyAll("c", "d")
        assertEquals(keys.sortedBy { it.toString() }, store.keys("d"))
        assertEquals(1L, store.revision("d", keys[0]))
    }

    @Test
    fun `failures are kept by key and cleared with null`() {
        val store = DocumentStore(ws())
        val key = DocKey("alpha", "mobile-banner", "en")
        assertEquals(emptyMap(), store.failures("c"))
        val failure = LayoutFailure("diagonal", "mobile-banner", "alpha", "en", "headline", "no room", 40.0, 30.0)
        store.setFailure("c", key, failure)
        assertEquals(mapOf("alpha/mobile-banner/en" to failure), store.failures("c"))
        store.setFailure("c", key, null)
        assertEquals(emptyMap(), store.failures("c"))
    }

    @Test
    fun `reviews and approvals round trip per key`() {
        val store = ReviewStore(ws())
        val key = DocKey("alpha", "story", "en")
        assertNull(store.readReview("c", key))
        val review = ReviewResult(key.toString(), 3, "2026-01-01T00:00:00Z", Status.WARNING, emptyList())
        store.writeReview("c", key, review)
        assertEquals(review, store.readReview("c", key))
        store.deleteReview("c", key)
        assertNull(store.readReview("c", key))
        assertEquals(emptyMap(), store.approvals("c"))
        store.approve("c", Approval("a/story/en", 3, "t", "fine"))
        store.approve("c", Approval("b/story/en", 1, "t"))
        assertEquals(setOf("a/story/en", "b/story/en"), store.approvals("c").keys)
        store.approve("c", Approval("a/story/en", 4, "t"))
        assertEquals(4L, store.approvals("c").getValue("a/story/en").revision)
        store.removeApproval("c", "a/story/en")
        assertEquals(setOf("b/story/en"), store.approvals("c").keys)
    }

    @Test
    fun `jobs and exports are listed newest first for their campaign`() {
        val jobs = JobStore(ws())
        fun job(id: String, campaign: String, at: String) = Job(
            id,
            JobKind.PRODUCE,
            campaign,
            JobStatus.SUCCEEDED,
            buildJsonObject { put("a", 1) },
            at
        )
        jobs.put(job("job_aaaaaaaaaaaa", "c", "2026-01-01T00:00:00Z"))
        jobs.put(job("job_bbbbbbbbbbbb", "c", "2026-01-03T00:00:00Z"))
        jobs.put(job("job_cccccccccccc", "other", "2026-01-02T00:00:00Z"))
        assertEquals(listOf("job_bbbbbbbbbbbb", "job_aaaaaaaaaaaa"), jobs.forCampaign("c").map { it.id })
        assertEquals("c", jobs.get("job_aaaaaaaaaaaa")!!.campaignId)
        assertNull(jobs.get("job_zzzzzzzzzzzz"))
        assertEquals(emptyList(), JobStore(Workspace(dir.resolve("empty"))).all())

        val exports = ExportStore(ws())
        fun record(id: String, at: String) = ExportRecord(
            id,
            "c",
            at,
            ExportFormat.PNG,
            listOf(ExportItem("a/story/en", "f.png", 1, Status.PASS, true, 10)),
            "c-$id.zip"
        )
        exports.put(record("exp_aaaaaaaaaaaa", "2026-01-01T00:00:00Z"))
        exports.put(record("exp_bbbbbbbbbbbb", "2026-01-02T00:00:00Z"))
        assertEquals(listOf("exp_bbbbbbbbbbbb", "exp_aaaaaaaaaaaa"), exports.list("c").map { it.id })
        assertEquals(emptyList(), exports.list("other"))
        assertEquals("exp_aaaaaaaaaaaa", exports.get("c", "exp_aaaaaaaaaaaa")!!.id)
        assertNull(exports.get("c", "exp_zzzzzzzzzzzz"))
    }

    @Test
    fun `an asset store writes the original once, makes a thumbnail, and a second store reads it back`() {
        val workspace = ws()
        val store = AssetStore(workspace)
        val image = inspectImage(pngBytes(50, 40))
        val asset = store.create(
            AssetDraft("Pack", AssetKind.PACKSHOT, "b", fileName = "pack.png"),
            image,
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = "t")
        )
        assertEquals(50, asset.file.width)
        assertTrue(Files.isRegularFile(store.originalPath(asset)))
        assertTrue(Files.isRegularFile(store.thumbnailPath(asset)))
        assertEquals("../../assets/${asset.id}/original.png", store.brandRelativePath(asset))
        assertEquals(asset, AssetStore(workspace).get(asset.id))
        val updated = store.update(asset.copy(name = "Renamed"))
        assertEquals("Renamed", AssetStore(workspace).require(asset.id).name)
        assertTrue(updated.updatedAt >= asset.updatedAt)
        assertFailsWith<ApiException> { store.require("ast_zzzzzzzzzzzz") }
        store.delete(asset.id)
        assertNull(AssetStore(workspace).get(asset.id))
    }

    @Test
    fun `a failed create leaves no half-written asset folder and no index entry`() {
        // The move that publishes asset.json fails, after the original and the thumbnail were written.
        val workspace = Workspace(dir.resolve("workspace")) { _, _ -> throw IOException("the file is locked") }
        val store = AssetStore(workspace)
        val image = inspectImage(pngBytes(50, 40))
        assertFailsWith<IOException> {
            store.create(
                AssetDraft("x", AssetKind.HERO, "b", fileName = "x.png"),
                image,
                Provenance(origin = AssetOrigin.UPLOADED, createdAt = "t")
            )
        }
        assertEquals(emptyList(), store.all())
        val folder = workspace.root.resolve("assets")
        assertTrue(
            !Files.exists(folder) || Files.list(folder).use { !it.findAny().isPresent },
            "no asset folder may remain"
        )
    }

    @Test
    fun `one damaged asset json does not hide the rest of the library`() {
        val workspace = ws()
        val store = AssetStore(workspace)
        val good = store.create(
            AssetDraft("good", AssetKind.HERO, "b", fileName = "g.png"),
            inspectImage(pngBytes(10, 10)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = "t")
        )
        val broken = workspace.root.resolve("assets/ast_aaaaaaaaaaaa")
        Files.createDirectories(broken)
        Files.writeString(broken.resolve("asset.json"), "{not json")
        assertEquals(listOf(good.id), AssetStore(workspace).all().map { it.id })
    }

    @Test
    fun `modify applies the change to the stored asset as one step`() {
        val store = AssetStore(ws())
        val a = store.create(
            AssetDraft("a", AssetKind.HERO, "b", fileName = "a.png"),
            inspectImage(pngBytes(10, 10)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = "t")
        )
        val threads = (1..8).map { n -> Thread { store.modify(a.id) { it.copy(tags = it.tags + "t$n") } } }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(8, store.require(a.id).tags.size, "no edit may be lost")
    }

    @Test
    fun `the palette of a picture is its main colors, most common first, and is repeatable`() {
        val image = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0xFF0000)
        g.fillRect(0, 0, 100, 60)
        g.color = Color(0x00FF00)
        g.fillRect(0, 60, 100, 30)
        g.color = Color(0x0000FF)
        g.fillRect(0, 90, 100, 10)
        g.dispose()
        val colors = suggestPalette(image)
        assertEquals(listOf("#FF0000", "#00FF00", "#0000FF"), colors)
        assertEquals(colors, suggestPalette(image))
        assertEquals(
            listOf("#336699"),
            suggestPalette(ImageIO.read(ByteArrayInputStream(pngBytes(20, 20, 0x336699))))
        )
        assertEquals(emptyList(), suggestPalette(BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)))
        assertNotNull(suggestPalette(image, k = 2).firstOrNull())
        assertEquals(2, suggestPalette(image, k = 2).size)
    }
}
