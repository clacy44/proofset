package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.store.Workspace
import io.github.clacy44.creative.studio.store.seedIfNeeded
import io.github.clacy44.creative.studio.store.willSeed
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

class BucketSyncTest {
    @TempDir
    lateinit var dir: Path

    private val bucket = MemoryObjectStore()
    private val ws by lazy { Workspace(dir.resolve("workspace"), WorkspaceMirror(bucket, "proofset")) }

    private fun inBucket(vararg files: Pair<String, String>) = files.forEach { (key, text) -> bucket.seed("proofset/$key", text.toByteArray()) }
    private fun local(key: String): Path = ws.root.resolve(key)
    private fun localKeys(): Set<String> = if (!Files.isDirectory(ws.root)) emptySet() else
        Files
            .walk(ws.root)
            .use { s -> s.filter { Files.isRegularFile(it) }.toList() }
            .map { ws.root.relativize(it).joinToString("/") { n -> n.toString() } }
            .toSet()

    @Test
    fun `an empty folder is filled from the bucket with the same bytes`() {
        inBucket(
            "workspace.json" to "{}",
            "campaigns/a/campaign.json" to "A",
            "campaigns/a/documents/p/f/en.json" to "D",
            "assets/x/thumb.jpg" to "T"
        )
        val report = fillFromBucket(ws)
        assertEquals(SyncReport(downloaded = 4, unchanged = 0, removed = 0, skipped = 0), report)
        assertEquals("A", Files.readString(local("campaigns/a/campaign.json")))
        assertEquals(
            setOf(
                "workspace.json",
                "campaigns/a/campaign.json",
                "campaigns/a/documents/p/f/en.json",
                "assets/x/thumb.jpg"
            ),
            localKeys()
        )
    }

    @Test
    fun `a file that matches is not fetched again, one that differs (even at the same size) is, and a local-only file goes with its empty folders`() {
        inBucket("workspace.json" to "{}", "campaigns/a/campaign.json" to "AAAA", "campaigns/a/brief.json" to "BBBB")
        Files.createDirectories(local("campaigns/a"))
        Files.writeString(local("workspace.json"), "{}")
        Files.writeString(local("campaigns/a/campaign.json"), "AAAA")
        Files.writeString(local("campaigns/a/brief.json"), "XXXX")
        Files.createDirectories(local("campaigns/gone/documents"))
        Files.writeString(local("campaigns/gone/documents/old.json"), "old")
        Files.writeString(local("stray.tmp"), "left by a crash")
        bucket.calls.clear()
        val report = fillFromBucket(ws)
        assertEquals(SyncReport(downloaded = 1, unchanged = 2, removed = 2, skipped = 0), report)
        assertEquals("BBBB", Files.readString(local("campaigns/a/brief.json")))
        assertEquals(
            listOf("get proofset/campaigns/a/brief.json"),
            bucket.calls.filter { it.startsWith("get") },
            "only the file that differs is fetched"
        )
        assertFalse(Files.exists(local("campaigns/gone")), "the folder that the removal emptied is gone")
        assertFalse(Files.exists(local("stray.tmp")))
    }

    @Test
    fun `an object whose ETag is not an MD5 is fetched again, because it cannot be compared`() {
        inBucket("workspace.json" to "{}", "campaigns/a/campaign.json" to "AAAA")
        bucket.plainEtags = false
        fillFromBucket(ws)
        bucket.calls.clear()
        val report = fillFromBucket(ws)
        assertEquals(2, report?.downloaded)
        assertEquals(2, bucket.calls.count { it.startsWith("get") }, "the two objects are fetched again")
    }

    @Test
    fun `fetching is a few at a time, never more than eight at once`() {
        inBucket("workspace.json" to "{}", *(1..30).map { "campaigns/a/documents/p/f/l$it.json" to "d$it" }.toTypedArray())
        bucket.delayMs = 30
        val report = fillFromBucket(ws)
        assertEquals(31, report?.downloaded)
        assertTrue(bucket.mostAtOnce in 2..8, "calls at once: ${bucket.mostAtOnce}")
        assertEquals(31, localKeys().size)
    }

    @Test
    fun `an empty bucket and an empty folder is a first start, and nothing is removed or fetched`() {
        assertEquals(SyncReport(0, 0, 0, 0), fillFromBucket(ws))
    }

    @Test
    fun `a bucket that holds objects but no workspace marker is an unfinished first start, refused with both ways out, and nothing is changed`() {
        inBucket("campaigns/a/campaign.json" to "A")
        Files.createDirectories(local("campaigns/mine"))
        Files.writeString(local("campaigns/mine/campaign.json"), "left over")
        val e = assertFailsWith<StorageStartException> { fillFromBucket(ws) }
        val message = e.message.orEmpty()
        assertContains(message, "s3://test-bucket/proofset holds files but no workspace.json")
        assertContains(message, "a first start in it was not finished")
        assertContains(message, "Use another S3_PREFIX, or remove the objects under s3://test-bucket/proofset.")
        assertFalse("Move" in message, "no advice to move a folder: that would not help")
        assertEquals(
            "left over",
            Files.readString(local("campaigns/mine/campaign.json")),
            "the refusal removes nothing"
        )
        assertFalse(Files.exists(local("campaigns/a/campaign.json")), "and fetches nothing")
    }

    @Test
    fun `a working copy is leveled to an empty prefix, so the files that only the folder has are removed and the studio then seeds`() {
        val workspace = openWorkspace(
            dir.resolve("workspace"),
            mapOf("S3_BUCKET" to "my-bucket"),
            openStore = { bucket }
        )
        Files.createDirectories(workspace.root.resolve("campaigns/old"))
        Files.writeString(workspace.root.resolve("campaigns/old/campaign.json"), "a copy of some other bucket")
        Files.writeString(workspace.root.resolve("workspace.json"), "{\"from\":\"elsewhere\"}")
        assertEquals(SyncReport(downloaded = 0, unchanged = 0, removed = 2, skipped = 0), fillFromBucket(workspace))
        assertEquals(
            emptyList(),
            Files.walk(workspace.root).use { s -> s.filter { Files.isRegularFile(it) }.toList() },
            "no file of the working copy is left"
        )
        assertFalse(Files.exists(workspace.root.resolve("campaigns")), "nor the folder that held it")
        assertTrue(willSeed(workspace), "an empty prefix is a first start")
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
            emptyMap(),
            workspace = workspace
        )
        assertTrue(runBlocking { seedIfNeeded(app) }, "the examples are seeded")
        assertNotNull(bucket.bytes("proofset/workspace.json"), "and reach the bucket")
        assertTrue(bucket.keys.any { it.startsWith("proofset/brands/") })
        assertNull(bucket.bytes("proofset/campaigns/old/campaign.json"))
    }

    @Test
    fun `the folder of a studio with no bucket is not touched by a start in S3 mode, and open, fill and seed leave its files byte for byte`() {
        val localFolder = dir.resolve("workspace")
        val mine = localFolder.resolve("campaigns/mine/campaign.json")
        Files.createDirectories(mine.parent)
        val bytes = byteArrayOf(0, 1, 2, 3, 127, -128, -1)
        Files.write(mine, bytes)
        Files.writeString(localFolder.resolve("workspace.json"), "{\"made\":\"on this computer\"}")
        val before = Files
            .walk(localFolder)
            .use { s -> s.toList() }
            .map { localFolder.relativize(it).toString() }
            .sorted()
        val workspace = openWorkspace(localFolder, mapOf("S3_BUCKET" to "my-bucket"), openStore = { bucket })
        assertNotEquals(localFolder.toAbsolutePath().normalize(), workspace.root, "the working copy is another folder")
        assertTrue(
            workspace.root.startsWith(dir.resolve("workspace-s3")),
            "beside the workspace folder, in the folder that only S3 mode uses: ${workspace.root}"
        )
        val app = StudioApp(
            StudioConfig(localFolder, DEFAULT_PORT, null, examplesFolder),
            emptyMap(),
            workspace = workspace
        )
        runBlocking { seedIfNeeded(app) }
        assertContentEquals(bytes, Files.readAllBytes(mine))
        assertEquals("{\"made\":\"on this computer\"}", Files.readString(localFolder.resolve("workspace.json")))
        assertEquals(
            before,
            Files.walk(localFolder).use { s -> s.toList() }.map { localFolder.relativize(it).toString() }.sorted(),
            "no file or folder was added or removed"
        )
        assertFalse(bucket.keys.any { it.contains("campaigns/mine") }, "and nothing of it reached the bucket")
    }

    @Test
    fun `an object whose name cannot be a file is skipped and counted, not fetched, and does not stop the start`() {
        inBucket(
            "workspace.json" to "{}",
            "campaigns/a/ok.json" to "ok",
            "campaigns/../outside.json" to "x",
            "campaigns//double.json" to "x",
            "campaigns/a/bad:name.json" to "x",
            "campaigns/a/con" to "x"
        )
        val report = fillFromBucket(ws)
        assertEquals(2, report?.downloaded)
        assertEquals(4, report?.skipped)
        assertEquals(setOf("workspace.json", "campaigns/a/ok.json"), localKeys())
        assertFalse(Files.exists(dir.resolve("workspace/campaigns/../outside.json").normalize()))
    }

    @Test
    fun `a bucket that cannot be listed or read stops the start with the reason`() {
        val denied = ObjectStoreException(StoreProblem.DENIED, "AWS did not allow this.")
        bucket.refusing = { operation, _ -> if (operation == "list") denied else null }
        assertContains(
            assertFailsWith<StorageStartException> { fillFromBucket(ws) }.message.orEmpty(),
            "AWS did not allow this."
        )
        inBucket("workspace.json" to "{}")
        bucket.refusing = { operation, _ -> if (operation == "get") denied else null }
        assertContains(
            assertFailsWith<StorageStartException> { fillFromBucket(ws) }.message.orEmpty(),
            "cannot be copied to this computer. AWS did not allow this."
        )
    }

    @Test
    fun `with no mirror there is nothing to do`() {
        assertNull(fillFromBucket(Workspace(dir.resolve("plain"))))
        assertContentEquals(emptyList<String>(), bucket.calls)
    }
}
