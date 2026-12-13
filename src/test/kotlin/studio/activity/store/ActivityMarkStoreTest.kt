package io.github.clacy44.creative.studio.activity.store

import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.model.JobSurface
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

class ActivityMarkStoreTest {
    @TempDir
    lateinit var dir: Path

    private var now = Instant.parse("2026-06-01T12:00:00Z")
    private val workspace by lazy { Workspace(dir.resolve("workspace")) }
    private val store by lazy { ActivityMarkStore(workspace) { now } }
    private val marksFile by lazy { workspace.resolve("activity", "marks.json") }

    private fun id(number: Int) = "job_" + number.toString().padStart(12, '0')

    @Test
    fun `there are no marks before the first change`() = runBlocking {
        assertEquals(emptyMap(), store.read().jobs)
        assertFalse(Files.exists(marksFile))
    }

    @Test
    fun `a malformed file is read as empty and the next change replaces it`() = runBlocking {
        Files.createDirectories(marksFile.parent)
        Files.writeString(marksFile, "{ this is not json")

        assertEquals(emptyMap(), store.read().jobs)
        assertEquals(emptyMap(), store.read().jobs, "and again, without a second failure")
        store.markSeen(listOf(id(1)))

        assertEquals(setOf(id(1)), store.read().jobs.keys)
        assertEquals(setOf(id(1)), studioJson.decodeFromString<ActivityMarks>(Files.readString(marksFile)).jobs.keys)
    }

    @Test
    fun `a file whose content is not a marks object is read as empty`() = runBlocking {
        Files.createDirectories(marksFile.parent)
        Files.writeString(marksFile, """{"jobs":{"job_aaaaaaaaaaaa":{"seenAt":"x"}}}""")

        assertEquals(emptyMap(), store.read().jobs)
    }

    @Test
    fun `seen and dismissed moments are set once and never moved`() = runBlocking {
        store.markSeen(listOf(id(1)))
        val firstSeen = now.toString()
        now = now.plusSeconds(60)
        store.markSeen(listOf(id(1), id(2)))
        store.dismiss(listOf(id(1)))
        val firstDismissed = now.toString()
        now = now.plusSeconds(60)
        store.dismiss(listOf(id(1)))

        val marks = store.read().jobs
        assertEquals(firstSeen, marks.getValue(id(1)).seenAt)
        assertEquals(firstDismissed, marks.getValue(id(1)).dismissedAt)
        assertEquals(firstSeen, marks.getValue(id(1)).at, "the mark keeps the moment it was first made")
        assertEquals(now.minusSeconds(60).toString(), marks.getValue(id(2)).seenAt)
        assertNull(marks.getValue(id(2)).dismissedAt)
    }

    @Test
    fun `an origin is replaced by a later one and survives a seen mark`() = runBlocking {
        val first = JobOrigin(JobSurface.EXPORT_PAGE, "/campaigns/alpha-camp/export")
        val second = JobOrigin(JobSurface.CAMPAIGN_CREATIVES, "/campaigns/alpha-camp")

        store.setOrigin(id(1), first)
        store.setOrigin(id(1), second)
        store.markSeen(listOf(id(1)))

        val mark = store.read().jobs.getValue(id(1))
        assertEquals(second, mark.origin)
        assertNotNull(mark.seenAt)
    }

    @Test
    fun `a write drops the marks older than 168 hours and keeps the ones at the limit`() = runBlocking {
        store.markSeen(listOf(id(1)))
        now = now.plus(1, ChronoUnit.HOURS)
        store.markSeen(listOf(id(2)))

        now = Instant.parse("2026-06-01T12:00:00Z").plus(MARKS_KEPT_HOURS, ChronoUnit.HOURS)
        store.markSeen(listOf(id(3)))
        assertEquals(setOf(id(1), id(2), id(3)), store.read().jobs.keys, "exactly 168 hours old is kept")

        now = now.plusSeconds(1)
        store.markSeen(listOf(id(4)))
        assertEquals(setOf(id(2), id(3), id(4)), store.read().jobs.keys, "the first mark is now older than 168 hours")

        now = now.plus(1, ChronoUnit.HOURS)
        store.dismiss(listOf(id(5)))
        assertEquals(setOf(id(3), id(4), id(5)), store.read().jobs.keys, "any write prunes")
    }

    @Test
    fun `twenty coroutines marking jobs at the same moment all land`() = runBlocking {
        coroutineScope {
            (1..20).map { number -> async(Dispatchers.Default) { store.markSeen(listOf(id(number))) } }.awaitAll()
        }

        assertEquals((1..20).map { id(it) }.toSet(), store.read().jobs.keys)
        assertEquals((1..20).map { id(it) }.toSet(), studioJson.decodeFromString<ActivityMarks>(Files.readString(marksFile)).jobs.keys)
    }
}
