package io.github.clacy44.creative.studio.activity.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.activity.model.ActivityPage
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

class ActivityRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val hours = ChronoUnit.HOURS
    private val minutes = ChronoUnit.MINUTES

    private fun ActivityPage.ids() = items.map { it.job.id }

    @Test
    fun `an empty workspace has an empty feed`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }

        assertEquals("""{"items":[]}""", client.get("/api/activity").bodyAsText())
    }

    @Test
    fun `a submitted job is active and unseen with all its events, and since gives only the newer ones`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val running = app.gatedJob(steps = 3)
        running.awaitEmitted()

        val all = client.activityPage().items.single()
        assertEquals(running.id, all.job.id)
        assertEquals(JobStatus.RUNNING, all.job.status)
        assertFalse(all.seen)
        assertEquals("Alpha Campaign", all.campaignName)
        assertEquals(listOf(1, 2, 3, 4, 5), all.job.events.map { it.seq }, "queued, started and three steps")
        assertEquals(listOf(3, 4, 5), client.activityPage("?since=${running.id}:2").items.single().job.events.map { it.seq })
        assertEquals(emptyList(), client.activityPage("?since=${running.id}:5").items.single().job.events)
        assertEquals(5, client.activityPage("?since=${running.id}:0").items.single().job.events.size)
        val other = client.activityPage("?since=job_zzzzzzzzzzzz:4")
        assertEquals(5, other.items.single().job.events.size, "a position for another job changes nothing")

        running.release()
        app.finished(running.id)
        val ended = client.activityPage().items.single()
        assertEquals(JobStatus.SUCCEEDED, ended.job.status)
        assertEquals(emptyList(), ended.job.events, "an ended job carries no events")
        assertFalse(ended.seen)
    }

    @Test
    fun `a bad since is a 400 with one sentence, and eight positions are fine`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val one = "job_aaaaaaaaaaaa"
        val nine = List(9) { "job_${it}aaaaaaaaaaa:1" }.joinToString(",")
        val eight = List(8) { "job_${it}aaaaaaaaaaa:1" }.joinToString(",")

        val bad = listOf(nine, "not-a-job:1", "$one:-1", one, "$one:", "$one:abc", "$one:1.5", "$one:1,$one:2", "$one:99999999999", ",")

        bad.forEach { since ->
            val error = assertError(client.get("/api/activity?since=$since"), HttpStatusCode.BadRequest, "bad_request")
            assertTrue(error.getValue("message").toString().contains("since"), since)
        }
        assertEquals(HttpStatusCode.OK, client.get("/api/activity?since=$eight").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/activity?since=").status, "an empty since is no positions")
        assertEquals(HttpStatusCode.OK, client.get("/api/activity?since=$one:0").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/activity?since=$one:2147483647").status, "the largest number an Int holds")
        val encoded = "$one%3A2%2C${one.replace("a", "b")}%3A3"
        assertEquals(HttpStatusCode.OK, client.get("/api/activity?since=$encoded").status, "as the page encodes it")
    }

    @Test
    fun `seen marks an ended job once, keeps the first moment, and ignores unknown jobs`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        job.release()
        app.finished(job.id)

        assertEquals(HttpStatusCode.NoContent, client.postJson("/api/activity/seen", idsBody(job.id, "job_zzzzzzzzzzzz")).status)
        assertTrue(client.activityPage().items.single().seen)
        val first = app.activityMarks.read().jobs.getValue(job.id).seenAt
        assertNotNull(first)
        assertEquals(setOf(job.id), app.activityMarks.read().jobs.keys, "an unknown job gets no mark")

        assertEquals(HttpStatusCode.NoContent, client.postJson("/api/activity/seen", idsBody(job.id)).status)
        assertEquals(first, app.activityMarks.read().jobs.getValue(job.id).seenAt, "a second call keeps the first moment")
        assertTrue(client.activityPage().items.single().seen)
    }

    @Test
    fun `a job marked seen while it was active is unseen when it ends, because the mark came before the end`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()

        assertEquals(HttpStatusCode.NoContent, client.postJson("/api/activity/seen", idsBody(job.id)).status)
        assertFalse(client.activityPage().items.single().seen)
        withContext(Dispatchers.IO) { Thread.sleep(50) }
        job.release()
        app.finished(job.id)

        assertNotNull(app.activityMarks.read().jobs.getValue(job.id).seenAt, "the mark was kept")
        assertFalse(client.activityPage().items.single().seen, "it did not see how the job ended")
    }

    @Test
    fun `a job marked seen after it ended is seen`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()
        job.release()
        app.finished(job.id)
        withContext(Dispatchers.IO) { Thread.sleep(50) }

        assertEquals(HttpStatusCode.NoContent, client.postJson("/api/activity/seen", idsBody(job.id)).status)

        assertTrue(client.activityPage().items.single().seen)
    }

    @Test
    fun `jobs that ended at the same moment keep one order from one read to the next`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val at = Instant.now().truncatedTo(minutes)
        (1..25).forEach { app.jobs.put(endedJob(it, at)) }

        val first = client.activityPage().ids()
        val second = client.activityPage().ids()

        assertEquals(20, first.size)
        assertEquals(first, second)
        assertEquals((1..20).map { "job_" + it.toString().padStart(12, '0') }, first, "ties go by job id")
    }

    @Test
    fun `the calls that mark jobs refuse an empty list, too many ids and an id that is not a job`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val tooMany = idsBody(*Array(21) { "job_${it.toString().padStart(12, '0')}" })

        listOf("/api/activity/seen", "/api/activity/dismiss").forEach { path ->
            assertError(client.postJson(path, idsBody()), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.postJson(path, tooMany), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.postJson(path, idsBody("job_aaaaaaaaaaaa", "nope")), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.postJson(path, """{"jobs":[]}"""), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.postJson(path, "not json"), HttpStatusCode.BadRequest, "bad_request")
        }
        assertEquals(emptyMap(), app.activityMarks.read().jobs)
    }

    @Test
    fun `dismiss removes an ended job from the feed for every window, and leaves an active job listed`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val ending = app.gatedJob()
        val running = app.gatedJob()
        ending.awaitEmitted()
        running.awaitEmitted()
        ending.release()
        app.finished(ending.id)

        assertEquals(setOf(running.id, ending.id), client.activityPage().ids().toSet())
        val dismissed = client.postJson("/api/activity/dismiss", idsBody(ending.id, running.id, "job_zzzzzzzzzzzz"))
        assertEquals(HttpStatusCode.NoContent, dismissed.status)
        assertEquals(listOf(running.id), client.activityPage().ids(), "the next read, from any window, no longer lists the ended job")
        assertNull(app.activityMarks.read().jobs[running.id], "an active job gets no mark")

        running.release()
        app.finished(running.id)
        assertEquals(listOf(running.id), client.activityPage().ids(), "the job that was active ends unseen and listed")
        assertFalse(client.activityPage().items.single().seen)
    }

    @Test
    fun `a cancelled job is listed as seen with no mark`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val job = app.gatedJob()
        job.awaitEmitted()

        assertEquals(HttpStatusCode.OK, client.post("/api/jobs/${job.id}/cancel").status)
        val item = client.activityPage().items.single()
        assertEquals(JobStatus.CANCELLED, item.job.status)
        assertTrue(item.seen)
        assertEquals(emptyMap(), app.activityMarks.read().jobs)
    }

    @Test
    fun `a job that fails is listed unseen with the sentence it failed with`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val failing = app.jobRunner.submit(JobKind.EXPORT, CAMPAIGN, fakeRequest) { throw JobFailure("The picture provider said no.") }
        app.finished(failing.id)

        val item = client.activityPage().items.single()
        assertEquals(JobStatus.FAILED, item.job.status)
        assertEquals("The picture provider said no.", item.job.error)
        assertFalse(item.seen)
    }

    @Test
    fun `a job that a restart cut short is listed as seen with the studio's sentence`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val at = Instant.now().truncatedTo(minutes)
        app.jobs.put(endedJob(1, at, status = JobStatus.RUNNING).copy(finishedAt = null))
        val restarted = JobRunner(app.jobs)

        assertEquals(JobStatus.FAILED, restarted.find("job_000000000001")?.status)
        val item = client.activityPage().items.single()
        assertEquals(JobStatus.FAILED, item.job.status)
        assertEquals("The studio was restarted while this job was running.", item.job.error)
        assertTrue(item.seen)
        assertEquals(emptyMap(), app.activityMarks.read().jobs)
    }

    @Test
    fun `a job that ended thirteen hours ago is not listed and one that ended eleven hours ago is`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val now = Instant.now()
        app.jobs.put(endedJob(1, now.minus(13, hours)))
        app.jobs.put(endedJob(2, now.minus(11, hours)))

        assertEquals(listOf("job_000000000002"), client.activityPage().ids())
    }

    @Test
    fun `twenty-five ended jobs make twenty items, with every active job kept and the newest ended jobs first`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val now = Instant.now().truncatedTo(minutes)
        (1..25).forEach { app.jobs.put(endedJob(it, now.minus(it.toLong(), minutes))) }
        val older = app.gatedJob()
        app.awaitClockPast(older)
        val newer = app.gatedJob()
        older.awaitEmitted()
        newer.awaitEmitted()

        val ids = client.activityPage().ids()
        assertEquals(20, ids.size)
        assertEquals(setOf(older.id, newer.id), ids.take(2).toSet(), "the active jobs come first")
        assertEquals(newer.id, ids.first(), "the active job created last is first")
        assertEquals((1..18).map { "job_" + it.toString().padStart(12, '0') }, ids.drop(2), "then the ended jobs, newest first")
        older.release()
        newer.release()
        app.finished(older.id)
        app.finished(newer.id)
    }

    @Test
    fun `two jobs of one campaign are two items`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val production = app.gatedJob(kind = JobKind.PRODUCE)
        val design = app.gatedJob(kind = JobKind.DESIGN_LAYOUT)
        production.awaitEmitted()
        design.awaitEmitted()

        val items = client.activityPage().items
        // Two jobs created in the same instant fall back to the order of their ids, so the test takes no meaning from the clock.
        val sameInstant = items.map { it.job.createdAt }.distinct().size == 1
        val expected = if (sameInstant) listOf(design.id, production.id).sorted() else listOf(design.id, production.id)

        assertEquals(expected, items.map { it.job.id })
        assertEquals(listOf("Alpha Campaign", "Alpha Campaign"), items.map { it.campaignName })
        production.release()
        design.release()
        app.finished(production.id)
        app.finished(design.id)
    }

    @Test
    fun `a picture job names its product, and no other job does`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        application { studioModule(app) }
        val picture = app.gatedJob(kind = JobKind.GENERATE_HERO, request = buildJsonObject { put("productId", "alpha") })
        val unknown = app.gatedJob(kind = JobKind.GENERATE_HERO, request = buildJsonObject { put("productId", "no-such") })
        picture.awaitEmitted()
        unknown.awaitEmitted()
        picture.release()
        unknown.release()
        app.finished(picture.id)
        app.finished(unknown.id)
        val production = app.gatedJob()
        production.awaitEmitted()

        val items = client.activityPage().items.associateBy { it.job.id }
        assertEquals("Alpha", items.getValue(picture.id).subject)
        assertNull(items.getValue(unknown.id).subject, "a product that is not in the brief has no name")
        assertNull(items.getValue(production.id).subject)
        production.release()
        app.finished(production.id)
    }

    @Test
    fun `a deleted campaign's ended jobs are not listed, and its active job is listed without a name`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign("kept-camp", "Kept")
        app.writeCampaign("gone-by-api", "Gone")
        app.writeCampaign("gone-by-folder", "Gone")
        application { studioModule(app) }
        val now = Instant.now().truncatedTo(minutes)
        app.jobs.put(endedJob(1, now, "kept-camp"))
        app.jobs.put(endedJob(2, now, "gone-by-api"))
        app.jobs.put(endedJob(3, now, "gone-by-folder"))
        val orphan = app.gatedJob(campaignId = "never-made")
        orphan.awaitEmitted()
        assertEquals(setOf(orphan.id, "job_000000000001", "job_000000000002", "job_000000000003"), client.activityPage().ids().toSet())

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/campaigns/gone-by-api").status)
        app.campaigns.delete("gone-by-folder")

        val items = client.activityPage().items
        assertEquals(setOf(orphan.id, "job_000000000001"), items.map { it.job.id }.toSet())
        assertNull(items.single { it.job.id == orphan.id }.campaignName)
        assertEquals("Kept", items.single { it.job.id == "job_000000000001" }.campaignName)
        orphan.release()
        app.finished(orphan.id)
    }
}

/** Returns once the clock reads later than the moment [job] was created, so a job submitted next gets a later created instant. */
private fun StudioApp.awaitClockPast(job: GatedJob) {
    val created = Instant.parse(assertNotNull(jobRunner.find(job.id)).createdAt)

    while (!Instant.now().isAfter(created))
        Thread.onSpinWait()
}
