package io.github.clacy44.creative.studio.activity.routes

import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.model.JobSurface
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

class JobOriginRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val creatives = JobOrigin(JobSurface.CAMPAIGN_CREATIVES, "/campaigns/$CAMPAIGN")

    private val sheet = JobOrigin(
        surface = JobSurface.PICTURES_SHEET,
        path = "/campaigns/$CAMPAIGN/products/alpha/pictures?well=backdrop&tab=generate",
        purpose = "background",
        well = "backdrop"
    )

    private fun body(origin: JobOrigin) = studioJson.encodeToString(JobOrigin.serializer(), origin)

    @Test
    fun `an origin is answered with 204 and then listed with its job`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        assertNull(client.activityPage().items.single().origin, "a job started by an older page has none")

        assertEquals(HttpStatusCode.NoContent, client.putJson("/api/jobs/${job.id}/origin", body(creatives)).status)
        assertEquals(creatives, client.activityPage().items.single().origin)

        job.release()
        app.finished(job.id)
        assertEquals(creatives, client.activityPage().items.single().origin, "and still after the job has ended")
    }

    @Test
    fun `an origin may be given for a job that has already ended`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        job.release()
        app.finished(job.id)

        assertEquals(HttpStatusCode.NoContent, client.putJson("/api/jobs/${job.id}/origin", body(sheet)).status)
        assertEquals(sheet, client.activityPage().items.single().origin)
    }

    @Test
    fun `a second origin replaces the first, and the same origin twice changes nothing`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()

        assertEquals(HttpStatusCode.NoContent, client.putJson("/api/jobs/${job.id}/origin", body(creatives)).status)
        assertEquals(HttpStatusCode.NoContent, client.putJson("/api/jobs/${job.id}/origin", body(sheet)).status)
        assertEquals(sheet, client.activityPage().items.single().origin)
        val held = app.activityMarks.read()

        assertEquals(HttpStatusCode.NoContent, client.putJson("/api/jobs/${job.id}/origin", body(sheet)).status)
        assertEquals(held, app.activityMarks.read(), "saying it again changes nothing")
        job.release()
        app.finished(job.id)
    }

    @Test
    fun `an unknown job is a 404 and a job id that is not one is a 400`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }

        assertError(client.putJson("/api/jobs/job_aaaaaaaaaaaa/origin", body(creatives)), HttpStatusCode.NotFound, "not_found")
        assertError(client.putJson("/api/jobs/not-a-job/origin", body(creatives)), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `an origin that fails a check is a 400 and keeps nothing`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        val url = "/api/jobs/${job.id}/origin"

        assertError(client.putJson(url, body(creatives.copy(path = "/campaigns/another-camp"))), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.putJson(url, body(creatives.copy(layerId = "layer-1"))), HttpStatusCode.BadRequest, "bad_request")
        val encoded = creatives.copy(path = "/campaigns/$CAMPAIGN/%2e%2e/another-camp")
        assertError(client.putJson(url, body(encoded)), HttpStatusCode.BadRequest, "bad_request")
        val unknownSurface = """{"surface":"somewhereElse","path":"/campaigns/$CAMPAIGN"}"""
        assertError(client.putJson(url, unknownSurface), HttpStatusCode.BadRequest, "bad_request")
        val extraField = """{"surface":"exportPage","path":"/campaigns/$CAMPAIGN","size":1}"""
        assertError(client.putJson(url, extraField), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.putJson(url, "not json"), HttpStatusCode.BadRequest, "bad_request")
        assertNull(client.activityPage().items.single().origin)
        assertEquals(emptyMap(), app.activityMarks.read().jobs)
        job.release()
        app.finished(job.id)
    }

    @Test
    fun `marks live in activity marks json and the jobs folder holds job files only`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        client.putJson("/api/jobs/${job.id}/origin", body(creatives))
        job.release()
        app.finished(job.id)

        val workspace = dir.resolve("workspace")
        assertTrue(Files.isRegularFile(workspace.resolve("activity").resolve("marks.json")))
        val names = withContext(Dispatchers.IO) {
            Files.list(workspace.resolve("jobs")).use { files -> files.map { it.fileName.toString() }.toList() }
        }
        assertEquals(listOf("${job.id}.json"), names)
    }
}
