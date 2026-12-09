package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * R5-4: no answer, job event or stored record written by the server carries an absolute path of the machine. The
 * workspace is in a folder with a recognizable name; every failure that can be reached is driven, and then every
 * answer, every job and every file the workspace holds is searched for that name (which no relative path, and no label,
 * contains) and for the folder the machine's home is in.
 */
@Tag("slow")
class MachinePathTest {
    @TempDir
    lateinit var dir: Path

    private val needle = "Zq7needle"
    private val folder = "ws-Zq7needle"
    private val seen = mutableListOf<String>()
    private val root get() = dir.resolve(folder).toAbsolutePath().normalize()

    private fun app(make: (GeneratorName) -> ImageGenerator = { FakeGenerator() }): StudioApp =
        providerApp(dir, folder = folder, make = make)

    private suspend fun HttpClient.see(url: String): String = get(url).bodyAsText().also { seen += it }

    private suspend fun HttpClient.seePost(url: String, body: String = "{}"): String = postJson(url, body)
        .bodyAsText()
        .also { seen += it }

    private fun spellings(app: StudioApp): List<String> {
        val absolute = app.workspace.root.toString()
        return listOf(
            needle,
            absolute,
            absolute.replace('\\', '/'),
            absolute.replace("\\", "\\\\"),
            System.getProperty("user.home").replace("\\", "\\\\")
        )
    }

    private fun assertClean(app: StudioApp, extra: List<String> = emptyList()) {
        val forms = spellings(app)
        for (text in seen + extra) for (form in forms) assertFalse(
            text.contains(form),
            "an answer carries $form: $text"
        )
        // Every file the workspace holds, the stored jobs among them.
        Files.walk(app.workspace.root).use { files ->
            files.filter { Files.isRegularFile(it) && !it.toString().endsWith(".png") && !it.toString().endsWith(".jpg") && !it.toString().endsWith(".ttf") }.forEach { file ->
                val text = Files.readString(file)
                for (form in forms) assertFalse(
                    text.contains(form),
                    "${app.workspace.root.relativize(file)} carries $form"
                )
            }
        }
    }

    private fun jobText(job: Job) = studioJson.encodeToString(Job.serializer(), job)

    @Test
    fun `a kit that cannot load, a missing font file and a missing logo file are told without a folder of the machine`() = testApplication {
        val app = app()
        application { studioModule(app) }
        assertEquals(200, client.build(GOLDEN, listOf(SQUARE_ES)).status.value)
        val kit = app.workspace.resolve("brands", "migasol")
        val font = kit.resolve("fonts").resolve("brand.ttf")
        val saved = withContext(Dispatchers.IO) { Files.readAllBytes(font) }
        val problems = mutableListOf<String>()
        // A missing font file.
        withContext(Dispatchers.IO) { Files.delete(font) }
        for (url in listOf("/api/brands/migasol", "/api/brands")) problems += client.see(url)
        app.renderContexts.invalidate("migasol")
        problems += client.see("$SQUARE_ES_PATH/render.png")
        problems += client.seePost("/api/campaigns/$GOLDEN/produce")
        withContext(Dispatchers.IO) { Files.write(font, saved) }
        // A missing logo file: the original of the kit's logo asset.
        val logo = app.assets.all().first { it.kind == AssetKind.LOGO && it.brandId == "migasol" }
        val original = app.assets.originalPath(logo)
        val logoBytes = withContext(Dispatchers.IO) { Files.readAllBytes(original).also { Files.delete(original) } }
        app.renderContexts.invalidate("migasol")
        problems += client.see("/api/brands/migasol")
        problems += client.see("$SQUARE_ES_PATH/render.png")
        problems += client.see("/api/assets/${logo.id}/original")
        withContext(Dispatchers.IO) { Files.delete(app.assets.thumbnailPath(logo)) }
        problems += client.see("/api/assets/${logo.id}/thumbnail")
        // An unreadable picture: the original is not a picture, and the thumbnail has to be made again from it.
        withContext(Dispatchers.IO) { Files.write(original, "this is not a picture".toByteArray()) }
        problems += client.see("/api/assets/${logo.id}/thumbnail")
        problems += client.see("/api/brands/migasol")
        withContext(Dispatchers.IO) { Files.write(original, logoBytes) }
        // A kit that cannot load at all: brand.json is not JSON, then not a kit.
        val brandFile = kit.resolve("brand.json")
        val brandText = withContext(Dispatchers.IO) { Files.readString(brandFile).also { Files.writeString(brandFile, "{ not json") } }
        app.renderContexts.invalidate("migasol")
        problems += client.see("/api/brands/migasol")
        problems += client.see("$SQUARE_ES_PATH/render.png")
        withContext(Dispatchers.IO) {
            Files.writeString(
                brandFile,
                brandText.replace(Regex("\"logo\"\\s*:\\s*\"[^\"]*\""), "\"logo\": \"../nowhere/logo.png\"")
            )
        }
        app.renderContexts.invalidate("migasol")
        problems += client.see("/api/brands/migasol")
        assertClean(app)
        // The words are still there to be of use: a person can tell which file, from the label.
        assertTrue(
            problems.any { it.contains("[workspace]") },
            "the loader's problems name the file relative to a label: ${problems.take(3)}"
        )
    }

    @Test
    fun `a saved creative that cannot be read and a failed export and a production run that failed are told without a folder of the machine`() = testApplication {
        val app = app {
            FakeGenerator(failure = { ImageGenerationException("cannot read $root/assets/hero.png: Access is denied") })
        }
        application { studioModule(app) }
        assertEquals(200, client.build(GOLDEN, listOf(SQUARE_ES)).status.value)
        // A stored creative that is damaged.
        val doc = app.workspace.documentFile(GOLDEN, "hot-cake-mix", "social-square", "es-MX")
        val good = withContext(Dispatchers.IO) { Files.readString(doc).also { Files.writeString(doc, it.take(it.length / 2)) } }
        client.see(SQUARE_ES_PATH)
        client.see("$SQUARE_ES_PATH/render.png")
        client.seePost("$SQUARE_ES_PATH/review")
        withContext(Dispatchers.IO) { Files.writeString(doc, good) }
        // An export with the kit's font gone: the creatives cannot be drawn, and the job says so.
        val font = app.workspace.resolve("brands", "migasol", "fonts", "brand.ttf")
        val saved = withContext(Dispatchers.IO) { Files.readAllBytes(font).also { Files.delete(font) } }
        app.renderContexts.invalidate("migasol")
        val exportStart = client.seePost("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"all\"}")
        val jobs = mutableListOf<String>()
        ignoringFailure { jobs += jobText(app.awaitJob(exportStart.obj().str("jobId"))) }
        withContext(Dispatchers.IO) { Files.write(font, saved) }
        app.renderContexts.invalidate("migasol")
        // A production run whose provider fails with a message that names the workspace.
        val c = app.campaigns.require("summer-refresh")
        val run = client.seePost("/api/campaigns/summer-refresh/produce", "{\"provider\":\"gemini\"}")
        ignoringFailure { jobs += jobText(app.awaitJob(run.obj().str("jobId"))) }
        val hero = client.seePost(
            "/api/campaigns/$GOLDEN/generations",
            "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":2,\"provider\":\"gemini\"}"
        )
        ignoringFailure { jobs += jobText(app.awaitJob(hero.obj().str("jobId"))) }
        assertTrue(jobs.isNotEmpty(), "at least one job ended and was read: ${c.id}")
        for (job in app.jobs.all()) seen += jobText(job)
        client.see("/api/campaigns/$GOLDEN/jobs")
        assertClean(app, jobs)
    }

    /** Runs [block] and drops what it throws, except the cancellation of the test itself. */
    private inline fun ignoringFailure(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // the job may have failed on purpose; what it said is read from the job store afterwards
        }
    }
}
