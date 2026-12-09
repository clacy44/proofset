package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.openWorkspace
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.request.delete
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

class KeyS3Test {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `in S3 mode a saved and a replaced key are in no object of the bucket and no file of the working copy, and the settings file is outside the working copy`() = testApplication {
        val bucket = MemoryObjectStore()
        val workspace = openWorkspace(
            dir.resolve("workspace"),
            mapOf("S3_BUCKET" to "my-bucket"),
            openStore = { bucket }
        )
        val studio = keyedStudio(
            dir, renderer = true, workspace = workspace,
            generator = { name, key -> FakeGenerator(id = name.flag, failure = { ImageGenerationException("Gemini returned HTTP 400: the key $key was refused, and the first was $KEY_ONE") }) }
        )
        val app = studio.app
        seedIfNeeded(app)
        application { studioModule(app) }
        assertTrue(bucket.keys.isNotEmpty(), "the seed reached the bucket")
        assertEquals(HttpStatusCode.OK, client.putJson("/api/settings/keys/gemini", """{"key":"$KEY_ONE"}""").status)
        val request = """{"productId":"hot-cake-mix","shape":"1:1","count":1,"provider":"gemini"}"""
        for (key in listOf(KEY_ONE, KEY_TWO)) {
            if (key == KEY_TWO) assertEquals(
                HttpStatusCode.OK,
                client.putJson("/api/settings/keys/gemini", """{"key":"$KEY_TWO"}""").status
            )
            val started = client.postJson("/api/campaigns/$GOLDEN/generations", request)
            app.awaitJob(started.bodyAsText().obj().str("jobId"))
        }
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/keys/gemini").status)
        for (name in bucket.keys) assertNoPiece(
            String(bucket.bytes(name)!!, Charsets.ISO_8859_1),
            "the bucket object $name",
            KEY_ONE,
            KEY_TWO
        )
        for (file in withContext(Dispatchers.IO) { Files.walk(app.workspace.root).use { s -> s.filter { Files.isRegularFile(it) }.toList() } }) {
            assertNoPiece(
                String(withContext(Dispatchers.IO) { Files.readAllBytes(file) }, Charsets.ISO_8859_1),
                "the working copy file $file",
                KEY_ONE,
                KEY_TWO
            )
        }
        assertFalse(studio.settingsFile.startsWith(app.workspace.root), "the settings file is not in the working copy")
        assertFalse(bucket.keys.any { it.contains(".env") }, "and no object of the bucket is the settings file")
    }
}
