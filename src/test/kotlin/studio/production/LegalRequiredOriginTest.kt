package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

/**
 * The copy's legalRequired mark reaches the document's origin on every path that builds or rebuilds a creative, so the
 * review's rule follows the brief.
 */
class LegalRequiredOriginTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val key = DocKey("citrus-sparkling-water", "social-square", "en")
    private val path = "/api/campaigns/$summer/documents/$key"

    @Test
    fun `the origin mark follows the brief on a first build, a rebuild, another layout and a production run`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }

        fun mark(value: Boolean) {
            val c = app.campaigns.require(summer)
            app.campaigns.write(c.copy(copy = c.copy.mapValues { (_, words) -> words.copy(legalRequired = value) }))
        }

        fun marked(): Boolean = app.documents.read(summer, key)!!.origin!!.legalRequired

        mark(true)
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key.toString())).status)
        assertEquals(true, marked(), "first build")
        mark(false)
        assertEquals(HttpStatusCode.OK, client.build(summer, listOf(key.toString()), mode = "rebuild").status)
        assertEquals(false, marked(), "rebuild after the mark was taken off")
        mark(true)
        val other = client.postJson("$path/rebuild", "{\"templateId\":\"fullbleed\"}")
        assertEquals(HttpStatusCode.OK, other.status, other.bodyAsText())
        assertEquals(true, marked(), "another layout")
        // A production run writes a creative that does not exist yet, through the pipeline's own layout.
        app.documents.delete(summer, key)
        val body = "{\"productIds\":[\"${key.productId}\"],\"formatIds\":[\"${key.formatId}\"],\"provider\":\"placeholder\"}"
        val started = client.postJson("/api/campaigns/$summer/produce", body)
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(true, marked(), "production run")
    }
}
