package io.github.clacy44.creative.studio.job

import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.io.TempDir

class JobRunnerUnreadableFileTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detach() = logs.detach()

    @Test
    fun `a job file that cannot be read, such as a kind of a later build, is skipped with one line and the runner starts, and a readable one is still brought up to date`() {
        val workspace = Workspace(dir.resolve("workspace"))
        val folder = Files.createDirectories(workspace.resolve("jobs"))
        Files.writeString(folder.resolve("job_000000000001.json"), """{"id":"job_000000000001","kind":"somethingLater","campaignId":"c","status":"running","request":{},"createdAt":"2026-12-11T10:00:00Z"}""")
        Files.writeString(folder.resolve("job_000000000002.json"), "not json at all")
        val running = Job("job_000000000003", JobKind.EXPORT, "c", JobStatus.RUNNING, JsonObject(emptyMap()), "2026-12-11T10:00:00Z")
        Files.writeString(folder.resolve("job_000000000003.json"), studioJson.encodeToString(Job.serializer(), running))
        val store = JobStore(workspace)

        val runner = JobRunner(store)

        assertNotNull(runner)
        assertEquals("2 job files could not be read and were left as they are.", logs.messages.distinct().single { "job files" in it })
        assertEquals(JobStatus.FAILED, store.get("job_000000000003")?.status, "control: a readable job that was running is marked failed as before")
        assertEquals("not json at all", Files.readString(folder.resolve("job_000000000002.json")), "the unreadable file is left as it is")
    }
}
