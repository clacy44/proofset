package io.github.clacy44.creative.studio.design.routes

import io.github.clacy44.creative.pipeline.template.plan.concept.styleSets
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.prompt.densitySentence
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.recordedFor
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val GENERATE = "/api/campaigns/$GOLDEN/layouts/generate"

private const val CHOICES_JSON = """
{
  "styles": [
    {
      "word": "minimal",
      "densities": ["quiet", "balanced"],
      "unavailable": [
        { "density": "rich", "why": "Minimal designs carry at most one decoration, so they cannot be Rich." }
      ]
    },
    { "word": "editorial", "densities": ["quiet", "balanced", "rich"], "unavailable": [] },
    { "word": "geometric", "densities": ["quiet", "balanced", "rich"], "unavailable": [] },
    { "word": "organic", "densities": ["quiet", "balanced", "rich"], "unavailable": [] },
    { "word": "bold", "densities": ["quiet", "balanced", "rich"], "unavailable": [] },
    {
      "word": "photoLed",
      "densities": ["quiet", "balanced"],
      "unavailable": [
        { "density": "rich", "why": "Photo-led designs carry at most one decoration, so they cannot be Rich." }
      ]
    }
  ],
  "densities": ["quiet", "balanced", "rich"]
}
"""

/** Style and density in the Redesign dialog: the words a request may carry, what it is refused for, and where they go. */
@Tag("slow")
class LayoutChoicesRouteTest {
    @TempDir
    lateinit var dir: Path

    private val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-split-window") }

    private val revisionSentence = "A revision keeps the style of the design it changes, so \"style\" and \"density\" are left out."

    @Test
    fun `the choices are every style in the dialog's order with the densities it allows and why not the others, as the 400 says it`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val text = client.getText("/api/layouts/choices")

        assertEquals(studioJson.parseToJsonElement(CHOICES_JSON), studioJson.parseToJsonElement(text), text)
        assertEquals(
            listOf("minimal", "editorial", "geometric", "organic", "bold", "photoLed"),
            text.obj().getValue("styles").jsonArray.map { it.jsonObject.str("word") }
        )
        assertEquals(0, scripted.calls.get())
    }

    @Test
    fun `the sentence of each density a style cannot have in the choices is the one the 400 gives for it`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }

        for (entry in client.getText("/api/layouts/choices").obj().getValue("styles").jsonArray.map { it.jsonObject }) {
            for (refused in entry.getValue("unavailable").jsonArray.map { it.jsonObject }) {
                val message = assertError(
                    client.postJson(GENERATE, "{\"style\":\"${entry.str("word")}\",\"density\":\"${refused.str("density")}\"}"),
                    HttpStatusCode.BadRequest,
                    "bad_request"
                ).str("message")

                assertTrue(message.startsWith(refused.str("why").removeSuffix(".") + ";"), message)
            }
        }

        assertEquals(0, scripted.calls.get())
    }

    @Test
    fun `a style or a density that is not one of the words is a 400 with the words and the first 20 characters of what was sent, before any job, file or call`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }

        assertEquals(
            "The \"style\" must be minimal, editorial, geometric, organic, bold or photoLed, but is \"brutalist and very l\".",
            assertError(
                client.postJson(GENERATE, "{\"style\":\"brutalist and very loud indeed\"}"),
                HttpStatusCode.BadRequest,
                "bad_request"
            ).str("message")
        )
        assertEquals(
            "The \"density\" must be quiet, balanced or rich, but is \"loud\".",
            assertError(client.postJson(GENERATE, "{\"density\":\"loud\"}"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertEquals(
            "The \"style\" must be minimal, editorial, geometric, organic, bold or photoLed, but is \"photo\".",
            assertError(client.postJson(GENERATE, "{\"style\":\"photo\"}"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertEquals(0, scripted.calls.get())
        assertEquals(0, app.jobs.forCampaign(GOLDEN).size)
        assertEquals(emptyList(), app.layouts.ids())
    }

    @Test
    fun `a revision that carries a style or a density is refused with its own sentence, before an unknown word is`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val imported = client.postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
        assertEquals(HttpStatusCode.Created, imported.status, imported.bodyAsText())
        val source = imported.bodyAsText().obj().str("id")
        val revise = "\"fromLayoutId\":\"$source\",\"direction\":\"calmer\""

        val extras = listOf(
            "\"style\":\"bold\"",
            "\"density\":\"rich\"",
            "\"style\":\"nonsense\"",
            "\"density\":\"nonsense\"",
            "\"style\":\"minimal\",\"density\":\"rich\""
        )

        for (extra in extras)
            assertEquals(
                revisionSentence,
                assertError(client.postJson(GENERATE, "{$revise,$extra}"), HttpStatusCode.BadRequest, "bad_request").str("message"),
                extra
            )

        assertEquals(0, scripted.calls.get())
        assertEquals(0, app.jobs.forCampaign(GOLDEN).size)
    }

    @Test
    fun `minimal with rich and photoLed with rich are refused with why and what the style allows, and every other pair is accepted`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }

        for (style in listOf("minimal", "photoLed")) {
            val name = if (style == "minimal") "Minimal" else "Photo-led"

            assertEquals(
                "$name designs carry at most one decoration, so they cannot be Rich; choose Quiet or Balanced.",
                assertError(
                    client.postJson(GENERATE, "{\"style\":\"$style\",\"density\":\"rich\"}"),
                    HttpStatusCode.BadRequest,
                    "bad_request"
                ).str("message"),
                style
            )
        }

        assertEquals(0, scripted.calls.get())
        assertEquals(0, app.jobs.forCampaign(GOLDEN).size)
        val accepted = client.postJson(GENERATE, "{\"count\":1,\"style\":\"minimal\",\"density\":\"balanced\"}")

        assertEquals(HttpStatusCode.Accepted, accepted.status)
        app.awaitJob(app.jobRunner.active(GOLDEN).single().id)
    }

    @Test
    fun `a request with a style and a density reaches the concepts, the prompts, the candidateStarted events, the job's request and the layouts' provenance`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"style\":\"geometric\",\"density\":\"rich\"}"))
        val set = styleSets.getValue(Style.GEOMETRIC)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("geometric", job.request.getValue("style").jsonPrimitive.content)
        assertEquals("rich", job.request.getValue("density").jsonPrimitive.content)
        val started = job.events("candidateStarted")
        assertEquals(3, started.size, job.events.toString())

        for (event in started) {
            assertEquals("geometric", event.data!!.getValue("style").jsonPrimitive.content)
            assertEquals("rich", event.data.getValue("density").jsonPrimitive.content)
        }

        val concepts = scripted.inputs.filter { "YOUR CONCEPT" in it }

        assertTrue(concepts.size >= 3, "every candidate asked at least once")

        for (input in concepts) {
            assertTrue(densitySentence(Density.RICH) in input, "the prompt tells the density")
            assertTrue(
                set.motifs.any { "motif: ${it.word}: " in input },
                "the prompt names a motif of the style's set"
            )
        }

        val saved = job.events("layoutSaved")
        assertTrue(saved.isNotEmpty(), job.events.toString())

        for (event in saved) {
            val layout = (app.layouts.lookup(event.data!!.str("layoutId")) as LayoutLookup.Found).layout

            assertEquals("geometric", layout.provenance.style)
            assertEquals("rich", layout.provenance.density)
        }
    }

    @Test
    fun `a request that names neither has no style and no density in the events, the job's request or the provenance`() = testApplication {
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(setOf("count"), job.request.keys)
        val started = job.events("candidateStarted").single().data!!
        assertFalse(started.containsKey("style") || started.containsKey("density"), started.toString())
        assertFalse(scripted.inputs.any { "density: " in it && "YOUR CONCEPT" in it }, "no density line")
        val layout = (app.layouts.lookup(job.events("layoutSaved").single().data!!.str("layoutId")) as LayoutLookup.Found).layout
        val text = studioJson.encodeToString(LayoutProvenance.serializer(), layout.provenance)

        assertFalse("\"style\"" in text || "\"density\"" in text, text)
    }

    @Test
    fun `the provenance writes a style and a density only when there are some`() {
        val plain = LayoutProvenance(promptVersion = 1, campaignId = "c", brandId = "b", attempts = 1, createdAt = "2026-12-10T00:00:00Z")
        val asked = plain.copy(style = "organic", density = "quiet")
        val serializer = LayoutProvenance.serializer()

        assertEquals(
            setOf("promptVersion", "campaignId", "brandId", "attempts", "createdAt"),
            studioJson.encodeToJsonElement(serializer, plain).jsonObject.keys
        )
        assertEquals(plain, studioJson.decodeFromString(serializer, studioJson.encodeToString(serializer, plain)))
        val written = studioJson.encodeToJsonElement(serializer, asked).jsonObject

        assertEquals("organic", written.str("style"))
        assertEquals("quiet", written.str("density"))
        assertEquals(asked, studioJson.decodeFromString(serializer, studioJson.encodeToString(serializer, asked)))
    }
}
