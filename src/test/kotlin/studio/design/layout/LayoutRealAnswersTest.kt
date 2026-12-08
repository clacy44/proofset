package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.statement.bodyAsText
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The campaign the three answers were made for: Larkwell's, whose photographs are scenes. */
private const val SUMMER = "summer-refresh"

/**
 * The three answers recorded on 2026-12-06 from gemini-4-hydrogen through the product
 * (src/test/resources/layout-answers/real-2026-12-06-*.json), unedited: each is the answer file the product stored for
 * one call. Each passes the strict reader and the written rules, and each is saved as a candidate on the first attempt.
 */
@Tag("slow")
class LayoutRealAnswersTest {
    private val wordLead = "real-2026-12-06-word-lead"

    @TempDir
    lateinit var dir: Path

    private val recorded = listOf(
        Pair("real-2026-12-06-picture-lead", "Larkwell Picture Lead"),
        Pair("real-2026-12-06-word-lead", "Larkwell Word Lead"),
        Pair("real-2026-12-06-color-frame", "Color Frame")
    )

    private fun answerText(file: String): String =
        Json.parseToJsonElement(recordedAnswer(file)).jsonObject.getValue("answer").jsonPrimitive.content

    /** The provider's reply (as the writer reads it) whose answer is [text]. */
    private fun replyWith(text: String): String = buildJsonObject {
        put("id", "int_recorded")
        put("status", "completed")
        put("steps", buildJsonArray {
            add(buildJsonObject {
                put("type", "model_output")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
            })
        })
    }.toString()

    @Test
    fun `each real answer passes the strict decode and the written rules`() {
        for ((file, name) in recorded) {
            val text = answerText(file)
            when (val accepted = acceptPlan(text, "real-answer")) {
                is PlanOk -> assertEquals(name, accepted.value.plan.name, file)
                is PlanRefused -> error("$file was refused: " + accepted.problems)
            }
        }
    }

    @Test
    fun `each real answer given as the reply to a one-layout request is saved as a candidate on the first attempt`() {
        // A request for a new design asks for a family and a ground of its own, which these answers (written before a
        // request did) do not keep: see the next test. A request to change a layout has no concept, so each answer is
        // read there by the gate and the proof alone, as it was. The answers are Larkwell's, written for the campaign
        // whose photographs are scenes; against the pack shot of the golden campaign the picture rules refuse every one
        // of them (LayoutPictureRulesTest says so), which is the rules at work and not what this test is about. The
        // word-lead answer was not here between the padding of the words at the top of a column (its tall shape was
        // refused by the proof for its button 8.5 px above the legal line) and the padding of words that touch words
        // (PlanInsets.kt): the button and the legal line move in from the side they share now, and the answer passes
        // the proof again.
        for ((file, name) in recorded) {
            var saved: List<String> = emptyList()
            testApplication {
                val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(file))) }
                val app = layoutApp(dir.resolve(file), scripted)
                application { studioModule(app) }
                val source = client.postJson(
                    "/api/campaigns/$SUMMER/layouts",
                    "{\"plan\":" + recordedText("good-split-window") + "}"
                ).bodyAsText().obj().str("id")
                val job = app.awaitJob(
                    client.startLayouts(
                        SUMMER,
                        "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
                    )
                )
                assertEquals(JobStatus.SUCCEEDED, job.status, "$file: " + job.error)
                assertEquals(1, scripted.calls.get(), file)
                assertTrue(
                    job.events("layoutRefused").isEmpty(),
                    "$file: " + job.events("layoutRefused").map { it.message + " " + it.problems() }
                )
                saved = job.events("layoutSaved").map { it.message }
                assertEquals(1, job.events("layoutSaved").single().number("attempts"), file)
            }
            assertEquals(listOf("Layout 1 is ready: $name."), saved, file)
        }
    }

    @Test
    fun `a real answer that the proof refuses for the campaign's own words is refused at the proof stage and is asked for again with the proof's sentence`() {
        // The answer that this test used to be about (word-lead) is saved now: its tall shape was refused for its
        // button ending 8.5 px above the legal line, the two pieces of copy that the words' padding moved too close
        // (the padding of the top side of a column that starts where the picture's window ends); since words that touch
        // words are padded too (PlanInsets.kt), the button and the legal line keep a fifth of a cell each from the side
        // they share, and the answer passes the proof (the test above). What stays proved here is the way a real answer
        // is refused at the proof stage and asked for again: a button text of 41 characters (the limit is 40) cannot be
        // laid out by any layout, so every size fails the proof whatever the plan is.
        testApplication {
            val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(wordLead))) }
            val app = layoutApp(dir.resolve("long-button-$wordLead"), scripted)
            application { studioModule(app) }
            val source = client
                .postJson("/api/campaigns/$SUMMER/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
                .bodyAsText()
                .obj()
                .str("id")
            val campaign = app.campaigns.require(SUMMER)
            app.campaigns.write(campaign.copy(copy = campaign.copy.mapValues { it.value.copy(cta = "x".repeat(41)) }))
            val job = app.awaitJob(
                client.startLayouts(
                    SUMMER,
                    "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
                )
            )
            assertEquals(JobStatus.FAILED, job.status)
            assertEquals("No layout passed the checks.", job.error)
            assertEquals(4, scripted.calls.get(), "one call and three repairs")
            val refusals = job.events("layoutRefused")
            assertEquals(
                listOf("proof", "proof", "proof", "proof"),
                refusals.map { it.data!!.getValue("stage").jsonPrimitive.content }
            )
            val sentence = refusals.first().problems().first()
            assertTrue(
                "cta: the button label has 41 characters; the limit is 40" in sentence,
                refusals.first().problems().toString()
            )
            assertTrue(". $sentence" in scripted.inputs[1], "the repair request carries the proof's sentence")
            assertTrue(job.events("layoutSaved").isEmpty())
        }
    }

    @Test
    fun `a real answer that leaves the family or the ground its candidate was asked for is refused at the concept stage, with a sentence that says which, and is asked for again until the attempts run out`() {
        for ((file, _) in recorded) {
            testApplication {
                val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(file))) }
                val app = layoutApp(dir.resolve("concept-$file"), scripted)
                application { studioModule(app) }
                val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
                assertEquals(JobStatus.FAILED, job.status, file)
                assertEquals("No layout passed the checks.", job.error, file)
                assertEquals(4, scripted.calls.get(), "$file: one call and three repairs")
                val refusals = job.events("layoutRefused")
                assertEquals(listOf("concept", "concept", "concept", "concept"), refusals.map { it.data!!.getValue("stage").jsonPrimitive.content }, file)
                assertTrue(refusals.first().problems().any { it.startsWith("type: is ") || " text area: the words sit on " in it }, "$file: " + refusals.first().problems())
                assertTrue(job.events("layoutSaved").isEmpty(), file)
            }
        }
    }
}
