package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.geminiCastSchema
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * What a job does when no setting names a path: it asks every candidate for an art direction and asks the model to cast the
 * request first, and when the cast call fails the studio's own cells cast it. Every studio here is built without the
 * pin the other tests take ([plainPath]), so the defaults are the ones the code has.
 */
@Tag("slow")
class DefaultPathJobTest {
    @TempDir
    lateinit var dir: Path

    private fun isCast(body: JsonObject): Boolean =
        body.getValue("response_format").jsonObject.getValue("schema").jsonObject == geminiCastSchema()

    private fun castRequests(scripted: ScriptedGemini): Int = scripted.bodies.count { isCast(studioJson.parseToJsonElement(it).jsonObject) }

    /** The cast call fails with a 500, and no candidate gets an answer it can use: the job is about what is asked, not what is made. */
    private fun failingCast() = ScriptedGemini { _, _, body -> if (isCast(body)) HttpReply(500, "{}") else modelReply("not an art direction") }

    private suspend fun StudioTestApplication.run(app: StudioApp): Job {
        application { studioModule(app) }

        return app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
    }

    /** The cast calls a job reports: a failed call is retried by the writer, and that is reported as one call. */
    private fun Job.castCalls(): Int = events("providerCall").count { it.data?.get("kind")?.jsonPrimitive?.content == "cast" }

    private fun Job.asked(): JsonObject = events("stageStarted").first { it.stage == "ask" }.data!!

    @Test
    fun `with no setting a job asks every candidate for an art direction after one call that casts the request, and a failed cast call leaves the studio's own cells`() =
        testApplication {
            val scripted = failingCast()
            val job = run(layoutApp(dir, scripted, pinned = false))

            assertEquals("directed", job.asked().str("path"))
            assertEquals("model", job.asked().str("cast"))
            assertEquals(1, job.castCalls(), "one call more than a plain job: the cast")

            val call = job.events("providerCall").single { it.data?.get("kind")?.jsonPrimitive?.content == "cast" }
            assertEquals("false", call.data!!.getValue("ok").jsonPrimitive.content)

            val told = job.events("layoutsCast").single()
            assertEquals("studio", told.data!!.str("by"))
            assertTrue("because the call failed: " in told.message, told.message)

            val started = job.events("candidateStarted")
            assertEquals(3, started.size)
            assertEquals(List(3) { "directed" }, started.map { it.data!!.str("path") })
            assertEquals(List(3) { "studio" }, started.map { it.data!!.str("cast") })
            assertTrue(job.events("layoutRefused").all { it.data!!.str("stage") != "cast" })
        }

    @Test
    fun `blank settings are no settings`() = testApplication {
        val scripted = failingCast()
        val job = run(layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "  ", LAYOUT_CAST_SETTING to ""), pinned = false))

        assertEquals("directed", job.asked().str("path"))
        assertEquals("model", job.asked().str("cast"))
        assertEquals(1, job.castCalls())
    }

    @Test
    fun `the words plain and studio are the way back, with no direction asked for and no cast`() = testApplication {
        val scripted = failingCast()
        val job = run(layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "plain", LAYOUT_CAST_SETTING to "studio"), pinned = false))

        assertTrue("path" !in job.asked().keys)
        assertTrue("cast" !in job.asked().keys)
        assertEquals(0, castRequests(scripted))
        assertTrue(job.events("layoutsCast").isEmpty())
    }

    @Test
    fun `a cast word that is not understood on the directed path is the studio's own cast, and no call is made for it`() = testApplication {
        val scripted = failingCast()
        val job = run(layoutApp(dir, scripted, extra = mapOf(LAYOUT_CAST_SETTING to "modelled"), pinned = false))

        assertEquals("directed", job.asked().str("path"))
        assertTrue("cast" !in job.asked().keys)
        assertEquals(0, castRequests(scripted))
        assertTrue(job.events("layoutsCast").isEmpty())
    }
}
