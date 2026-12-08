package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.store.SeedException
import io.github.clacy44.creative.studio.store.Workspace
import io.github.clacy44.creative.studio.store.replaceFile
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import org.junit.jupiter.api.io.TempDir

private val refusal = ObjectStoreException(
    StoreProblem.OFFLINE,
    "AWS cannot be reached. Check the network connection and try again."
)

class MirrorTest {
    @TempDir
    lateinit var dir: Path

    private val bucket = MemoryObjectStore()
    private fun workspace(): Workspace = Workspace(dir.resolve("workspace"), WorkspaceMirror(bucket, "proofset"))
    private fun filesOf(ws: Workspace): Map<String, ByteArray> =
        Files.walk(ws.root).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { ws.root.relativize(it).joinToString("/") { n -> n.toString() } to Files.readAllBytes(it) }

    @Test
    fun `a write goes to the bucket under the prefix and to the folder, with the same bytes, and leaves no temporary file`() {
        val ws = workspace()
        ws.writeBytes(ws.resolve("campaigns", "summer", "campaign.json"), "{\"a\":1}".toByteArray())
        assertContentEquals("{\"a\":1}".toByteArray(), bucket.bytes("proofset/campaigns/summer/campaign.json"))
        assertEquals(setOf("campaigns/summer/campaign.json"), filesOf(ws).keys)
        assertEquals(bucket.keys.map { it.removePrefix("proofset/") }.toSet(), filesOf(ws).keys)
    }

    @Test
    fun `a put that fails leaves the folder as it was, and the caller gets the worded reason`() {
        val ws = workspace()
        val file = ws.resolve("campaigns", "summer", "campaign.json")
        ws.writeBytes(file, "old".toByteArray())
        bucket.refusing = { operation, _ -> if (operation == "put") refusal else null }
        val e = assertFailsWith<ObjectStoreException> { ws.writeBytes(file, "new".toByteArray()) }
        assertEquals("AWS cannot be reached. Check the network connection and try again.", e.message)
        assertEquals("old", Files.readString(file), "the file on disk is the old one")
        assertContentEquals("old".toByteArray(), bucket.bytes("proofset/campaigns/summer/campaign.json"))
        val fresh = ws.resolve("campaigns", "other", "campaign.json")
        assertFailsWith<ObjectStoreException> { ws.writeBytes(fresh, "x".toByteArray()) }
        assertFalse(Files.exists(fresh), "a file that is new is not created")
        assertEquals(
            setOf("campaigns/summer/campaign.json"),
            filesOf(ws).keys,
            "nothing else, not even a temporary file or an empty folder's file"
        )
    }

    @Test
    fun `a file that must be new is refused when it exists, before anything is sent`() {
        val ws = workspace()
        val file = ws.resolve("assets", "ast_x", "original.png")
        ws.createBytes(file, byteArrayOf(1))
        bucket.calls.clear()
        assertFailsWith<FileAlreadyExistsException> { ws.createBytes(file, byteArrayOf(2)) }
        assertEquals(emptyList(), bucket.calls)
        assertContentEquals(byteArrayOf(1), Files.readAllBytes(file))
    }

    @Test
    fun `a batch is all or nothing, a refused file puts the bucket back and changes nothing on disk`() {
        val ws = workspace()
        val a = ws.resolve("brands", "x", "brand.json")
        val b = ws.resolve("brands", "x", "kit.json")
        ws.writeBytes(a, "a-old".toByteArray())
        bucket.refusing = { operation, key -> if (operation == "put" && key.endsWith("kit.json")) refusal else null }
        assertFailsWith<ObjectStoreException> { ws.writeAll(listOf(a to "a-new".toByteArray(), b to "b-new".toByteArray()), inOrder = true) }
        assertEquals("a-old", Files.readString(a))
        assertFalse(Files.exists(b))
        assertContentEquals(
            "a-old".toByteArray(),
            bucket.bytes("proofset/brands/x/brand.json"),
            "brand.json was sent first and is put back"
        )
        assertNull(bucket.bytes("proofset/brands/x/kit.json"))
    }

    @Test
    fun `a delete goes to the bucket first and a refused delete keeps the file`() {
        val ws = workspace()
        val file = ws.resolve("jobs", "job_1.json")
        ws.writeBytes(file, "{}".toByteArray())
        bucket.refusing = { operation, _ -> if (operation == "delete") refusal else null }
        assertFailsWith<ObjectStoreException> { ws.delete(file) }
        assertTrue(Files.exists(file))
        assertNotNull(bucket.bytes("proofset/jobs/job_1.json"))
        bucket.refusing = { _, _ -> null }
        ws.delete(file)
        assertFalse(Files.exists(file))
        assertNull(bucket.bytes("proofset/jobs/job_1.json"))
        ws.delete(file)
    }

    @Test
    fun `deleting a folder removes its objects and files, and not those of a folder whose name only starts the same way`() {
        val ws = workspace()
        listOf("campaigns/ab/campaign.json", "campaigns/ab/documents/p/f/en.json", "campaigns/abc/campaign.json").forEach { ws.writeBytes(ws.root.resolve(it), it.toByteArray()) }
        ws.deleteTree(ws.campaignDir("ab"))
        assertEquals(setOf("proofset/campaigns/abc/campaign.json"), bucket.keys)
        assertEquals(setOf("campaigns/abc/campaign.json"), filesOf(ws).keys)
        assertFalse(Files.exists(ws.campaignDir("ab")))
    }

    @Test
    fun `a refused folder delete leaves the folder`() {
        val ws = workspace()
        ws.writeBytes(ws.root.resolve("campaigns/ab/campaign.json"), byteArrayOf(1))
        bucket.refusing = { operation, _ -> if (operation == "delete") refusal else null }
        assertFailsWith<ObjectStoreException> { ws.deleteTree(ws.campaignDir("ab")) }
        assertTrue(Files.exists(ws.root.resolve("campaigns/ab/campaign.json")))
    }

    @Test
    fun `a folder delete that is refused part way has already removed the record file, so the next start does not show it, and the folder here is unchanged`() {
        val ws = workspace()
        ws.writeBytes(ws.workspaceFile, "{}".toByteArray())
        val files = buildList {
            add("campaigns/ab/campaign.json")
            (1..4).mapTo(this) { "campaigns/ab/documents/p/f/l$it.json" }
            add("campaigns/abc/campaign.json")
        }
        files.forEach { ws.writeBytes(ws.root.resolve(it), it.toByteArray()) }
        val deletes = AtomicInteger()
        bucket.refusing = { operation, _ -> if (operation == "delete" && deletes.incrementAndGet() == 3) refusal else null }
        assertFailsWith<ObjectStoreException> { ws.deleteTree(ws.campaignDir("ab")) }
        assertNull(bucket.bytes("proofset/campaigns/ab/campaign.json"), "the record file went first, on its own")
        assertTrue(
            bucket.keys.any { it.startsWith("proofset/campaigns/ab/documents/") },
            "the refused delete left some of the files"
        )
        assertEquals(
            files.toSet(),
            filesOf(ws).keys.filter { it != "workspace.json" }.toSet(),
            "nothing was removed from the folder"
        )
        bucket.refusing = { _, _ -> null }
        fillFromBucket(ws)
        assertEquals(
            listOf("abc"),
            CampaignStore(ws).ids(),
            "the half deleted campaign is absent at the next start, and the other one is there"
        )
    }

    @Test
    fun `a copied folder is sent a few at a time, never more than eight at once`() {
        val ws = workspace()
        val files = (1..24).map { "campaigns/a/documents/p/f/l$it.json" }
        files.forEach { ws.writeBytes(ws.root.resolve(it), it.toByteArray()) }
        bucket.delayMs = 30
        ws.copyTree(ws.resolve("campaigns", "a", "documents"), ws.resolve("campaigns", "b", "documents"))
        assertTrue(bucket.mostAtOnce in 2..8, "calls at once: ${bucket.mostAtOnce}")
        assertEquals(48, bucket.keys.size)
        assertEquals(bucket.keys.map { it.removePrefix("proofset/") }.toSet(), filesOf(ws).keys)
    }

    @Test
    fun `a copy that the bucket refuses creates nothing on disk`() {
        val ws = workspace()
        ws.writeBytes(ws.root.resolve("campaigns/a/documents/p/f/en.json"), byteArrayOf(1))
        bucket.refusing = { operation, _ -> if (operation == "put") refusal else null }
        assertFailsWith<IOException> { ws.copyTree(ws.resolve("campaigns", "a", "documents"), ws.resolve("campaigns", "b", "documents")) }
        assertFalse(Files.exists(ws.campaignDir("b")))
    }

    @Test
    fun `a copy that the bucket refuses part way leaves no key under the target and no folder on disk, and the source is as it was`() {
        val ws = workspace()
        val sources = (1..8).map { "campaigns/a/documents/p/f/l$it.json" }
        sources.forEach { ws.writeBytes(ws.root.resolve(it), it.toByteArray()) }
        val puts = AtomicInteger()
        bucket.refusing = { operation, _ -> if (operation == "put" && puts.incrementAndGet() == 4) refusal else null }
        assertFailsWith<ObjectStoreException> { ws.copyTree(ws.resolve("campaigns", "a", "documents"), ws.resolve("campaigns", "b", "documents")) }
        assertTrue(puts.get() >= 4, "the fourth put was reached: ${puts.get()}")
        assertTrue(
            bucket.keys.none { it.startsWith("proofset/campaigns/b/") },
            "the bucket holds nothing under the target: ${bucket.keys}"
        )
        assertFalse(Files.exists(ws.campaignDir("b")), "no folder was made on disk")
        assertEquals(sources.map { "proofset/$it" }.toSet(), bucket.keys, "the source's objects are as they were")
        assertEquals(sources.toSet(), filesOf(ws).keys)
    }

    @Test
    fun `a copy writes the same bytes to the bucket and to the folder, and reads nothing back from the bucket`() {
        val ws = workspace()
        ws.writeBytes(ws.root.resolve("campaigns/a/documents/p/f/en.json"), "first".toByteArray())
        ws.writeBytes(ws.root.resolve("campaigns/a/documents/p/f/es.json"), "segundo".toByteArray())
        bucket.calls.clear()
        ws.copyTree(ws.resolve("campaigns", "a", "documents"), ws.resolve("campaigns", "b", "documents"))
        assertTrue(bucket.calls.none { it.startsWith("get") })
        listOf("en" to "first", "es" to "segundo").forEach { (locale, text) ->
            assertContentEquals(text.toByteArray(), bucket.bytes("proofset/campaigns/b/documents/p/f/$locale.json"))
            assertContentEquals(
                text.toByteArray(),
                Files.readAllBytes(ws.root.resolve("campaigns/b/documents/p/f/$locale.json"))
            )
        }
    }

    @Test
    fun `a write whose file cannot be moved into place puts the bucket back to what the folder holds, and the caller gets the failure`() {
        var locked = false
        val ws = Workspace(dir.resolve("workspace"), WorkspaceMirror(bucket, "proofset")) { from, to -> if (locked) throw IOException("the file is locked") else replaceFile(from, to) }
        val file = ws.resolve("campaigns", "summer", "campaign.json")
        ws.writeBytes(file, "old".toByteArray())
        locked = true
        assertFailsWith<IOException> { ws.writeBytes(file, "new".toByteArray()) }
        assertContentEquals(
            "old".toByteArray(),
            bucket.bytes("proofset/campaigns/summer/campaign.json"),
            "the bucket keeps the old bytes"
        )
        assertEquals("old", Files.readString(file))
        val fresh = ws.resolve("campaigns", "other", "campaign.json")
        assertFailsWith<IOException> { ws.writeBytes(fresh, "x".toByteArray()) }
        assertNull(
            bucket.bytes("proofset/campaigns/other/campaign.json"),
            "a file that was never made on disk is not left in the bucket"
        )
        assertFalse(Files.exists(fresh))
    }

    @Test
    fun `text that is not valid Unicode is refused when it is encoded, not written with a question mark`() {
        val ws = Workspace(dir.resolve("plain"))
        assertFailsWith<CharacterCodingException> { ws.encodeJson("lone \ud800 surrogate", String.serializer()) }
        assertContentEquals(
            "\"caf\u00e9\"".toByteArray(Charsets.UTF_8),
            ws.encodeJson("caf\u00e9", String.serializer())
        )
    }

    @Test
    fun `a file that the bucket refuses to take from the disk is not moved into place and its temporary file stays where the caller left it`() {
        val ws = workspace()
        val part = ws.resolve("campaigns", "a", "exports", "e1", "a-e1.zip.part")
        Files.createDirectories(part.parent)
        Files.write(part, byteArrayOf(9))
        bucket.refusing = { operation, _ -> if (operation == "put") refusal else null }
        assertFailsWith<ObjectStoreException> { ws.publish(part, ws.resolve("campaigns", "a", "exports", "e1", "a-e1.zip")) }
        assertFalse(Files.exists(ws.resolve("campaigns", "a", "exports", "e1", "a-e1.zip")), "the target was not made")
        assertTrue(
            Files.exists(part),
            "the part file is the caller's to remove (the exporter removes the whole export folder)"
        )
        assertTrue(bucket.keys.isEmpty())
    }

    @Test
    fun `a file that is queued with no bucket is written before write returns, so the file is there and a failure comes from that call`() = runBlocking {
        val ws = Workspace(dir.resolve("plain"))
        val batch = ws.uploads()
        val file = ws.root.resolve("campaigns/a/exports/e1/f.png")
        batch.write(file, byteArrayOf(1))
        assertTrue(Files.exists(file), "the file exists as soon as write returns")
        batch.finish()
        val locked = Workspace(dir.resolve("locked")) { _, _ -> throw IOException("the file is locked") }
        val failing = locked.uploads()
        assertFailsWith<IOException> { failing.write(locked.root.resolve("campaigns/a/exports/e1/f.png"), byteArrayOf(2)) }
        failing.abandon()
    }

    @Test
    fun `a finished file is sent from the disk and then moved into place`() {
        val ws = workspace()
        val part = ws.resolve("campaigns", "a", "exports", "e1", "a-e1.zip.part")
        Files.createDirectories(part.parent)
        Files.write(part, byteArrayOf(9, 9, 9))
        ws.publish(part, ws.resolve("campaigns", "a", "exports", "e1", "a-e1.zip"))
        assertContentEquals(byteArrayOf(9, 9, 9), bucket.bytes("proofset/campaigns/a/exports/e1/a-e1.zip"))
        assertEquals(setOf("campaigns/a/exports/e1/a-e1.zip"), filesOf(ws).keys)
    }

    @Test
    fun `queued writes run a few at a time and finish reports a failure`() = runBlocking {
        val ws = workspace()
        bucket.delayMs = 20
        val batch = ws.uploads()
        (1..20).forEach { batch.write(ws.root.resolve("campaigns/a/exports/e1/f$it.png"), byteArrayOf(it.toByte())) }
        batch.finish()
        assertEquals(20, filesOf(ws).size)
        assertTrue(bucket.mostAtOnce in 2..8, "calls at once: ${bucket.mostAtOnce}")
        bucket.refusing = { operation, _ -> if (operation == "put") refusal else null }
        val failing = ws.uploads()
        failing.write(ws.root.resolve("campaigns/a/exports/e2/f.png"), byteArrayOf(1))
        assertFailsWith<ObjectStoreException> { failing.finish() }
        assertFalse(Files.exists(ws.root.resolve("campaigns/a/exports/e2/f.png")))
        failing.abandon()
    }

    @Test
    fun `with no bucket set nothing calls an object store, and the workspace has no mirror`() {
        val ws = openWorkspace(
            dir.resolve("plain"),
            mapOf("GEMINI_API_KEY" to "x"),
            openStore = { error("the bucket must not be opened") }
        )
        assertNull(ws.mirror)
        ws.writeBytes(ws.resolve("a.json"), byteArrayOf(1))
        ws.deleteTree(ws.resolve("a.json").parent.resolve("none"))
        assertEquals(emptyList(), bucket.calls)
        assertNull(openWorkspace(dir.resolve("blank"), mapOf("S3_BUCKET" to "  "), openStore = { error("must not be opened") }).mirror)
    }

    @Test
    fun `a bucket that is set is checked at once, with S3_PREFIX or the default prefix`() {
        val ws = openWorkspace(dir.resolve("a"), mapOf("S3_BUCKET" to "my-bucket"), openStore = { bucket })
        assertEquals("s3://test-bucket/proofset", ws.mirror?.location)
        assertEquals(listOf("check "), bucket.calls)
        assertEquals(
            "s3://test-bucket/demo/day1",
            openWorkspace(
                dir.resolve("b"),
                mapOf("S3_BUCKET" to "my-bucket", "S3_PREFIX" to "/demo/day1/"),
                openStore = { bucket }
            ).mirror?.location
        )
    }

    @Test
    fun `a bucket that cannot be used stops the start with the reason, and does not fall back to the folder`() {
        val missing = ObjectStoreException(
            StoreProblem.NO_BUCKET,
            "The bucket my-bucket was not found. Check the bucket name (S3_BUCKET) and the region."
        )
        bucket.refusing = { operation, _ -> if (operation == "check") missing else null }
        val e = assertFailsWith<StorageStartException> { openWorkspace(dir.resolve("a"), mapOf("S3_BUCKET" to "my-bucket"), openStore = { bucket }) }
        assertContains(e.message.orEmpty(), "The bucket my-bucket was not found")
        assertContains(e.message.orEmpty(), "does not fall back")
        assertFalse(Files.exists(dir.resolve("a")), "nothing was made on disk")
        assertIs<SeedException>(e, "the entry points that catch a SeedException word it for the person")
        listOf("../x", "a//b", "..").forEach { prefix ->
            assertFailsWith<StorageStartException>(prefix) { openWorkspace(dir.resolve("c"), mapOf("S3_BUCKET" to "b", "S3_PREFIX" to prefix), openStore = { bucket }) }
        }
    }
}
