package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.isRepair
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.ok
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.recordedAnswer
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.shapeOfSentence
import io.github.clacy44.creative.studio.design.look.shownFaults
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.ktor.client.statement.bodyAsText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The picture rules as the designer runs them: the three answers the model gave in the owner's test run
 * (src/test/resources/layout-answers/owner-run-*.json, the answer texts of three answer files, unedited) each shown the
 * seeded pack shot of the golden campaign's first product. The layouts the owner saw were saved; each of these answers
 * is now refused at the picture stage with a sentence that says what is wrong with the picture and where.
 */
@Tag("slow")
class LayoutPictureRulesTest {
    @TempDir
    lateinit var dir: Path

    private fun answerFile(app: StudioApp, job: Job, index: Int): JsonObject =
        studioJson.parseToJsonElement(
            Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-$index-1.json"))
        ).jsonObject

    private fun answerText(file: String): String = Json
        .parseToJsonElement(recordedAnswer(file))
        .jsonObject
        .getValue("answer")
        .jsonPrimitive.content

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

    /** The sentences each owner-run answer is refused with on the seeded photograph, as the picture rules word them. */
    private val owners = listOf(
        Pair(
            "owner-run-panel-over-half-the-product",
            // The studio fits zoom and focus first (PlanFitTest), so the product it covers is the larger one: columns 3
            // to 8 where the answer's own values had it in 4 to 7.
            listOf("square panel 1 (Square social 1080x1080): it covers 50% of the product, which lies in columns 3 to 8 and rows 3 to 10 (counted from 0); move panel 1 off the product or move the window")
        ),
        Pair(
            "owner-run-product-cut-to-a-strip",
            // The studio fits first, so what is left of the cut is what no zoom or focus clears: the sentence offers
            // the window only, where it once offered the zoom and focus too.
            listOf("tall picture (Half-page 300x600): the product is cut at the bottom (20% of its height is out of view); make the window taller")
        )
    )

    /**
     * The recorded answer of the owner's test run whose picture is only three rows tall in the tall shape
     * (owner-run-picture-too-short-for-the-artboard) cut the product at the bottom of the story by 10 percent and was
     * refused for it. The tall shape is the half-page alone since the story is laid out as a square size
     * (StoryFrame.kt): the half-page cuts it by 3 percent, and the fit, which now changes the tall shape too, mends
     * that, so the answer is saved at its first request.
     */
    @Test
    fun `the owner's answer with the picture three rows tall is no longer refused, the half-page being the tall shape and the fit mending its 3 percent cut`() {
        val file = "owner-run-picture-too-short-for-the-artboard"
        testApplication {
            val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(file))) }
            val app = layoutApp(dir.resolve(file), scripted)
            app.unsplit()
            application { studioModule(app) }
            val source = client.postJson(
                "/api/campaigns/$GOLDEN/layouts",
                "{\"plan\":" + recordedText("good-split-window") + "}"
            ).bodyAsText().obj().str("id")
            val job = app.awaitJob(
                client.startLayouts(
                    GOLDEN,
                    "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
                )
            )
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            assertEquals(1, scripted.calls.get())
            assertEquals(1, job.events("layoutSaved").size)
        }
    }

    @Test
    fun `each answer of the owner's test run that shows the product badly is refused at the picture stage on the seeded photograph, and is asked for again once with the reasons`() {
        for ((file, sentences) in owners) {
            testApplication {
                val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(file))) }
                val app = layoutApp(dir.resolve(file), scripted)
                app.unsplit()
                application { studioModule(app) }
                // A revision has no concept, so the answer reaches the picture rules whatever its family is.
                val source = client.postJson(
                    "/api/campaigns/$GOLDEN/layouts",
                    "{\"plan\":" + recordedText("good-split-window") + "}"
                ).bodyAsText().obj().str("id")
                val job = app.awaitJob(
                    client.startLayouts(
                        GOLDEN,
                        "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
                    )
                )
                assertEquals(JobStatus.FAILED, job.status, file)
                assertEquals("No layout passed the checks.", job.error, file)
                assertEquals(4, scripted.calls.get(), "$file: one call and three repairs")
                val refusals = job.events("layoutRefused")
                assertEquals(
                    List(4) { "picture" },
                    refusals.map { it.data!!.getValue("stage").jsonPrimitive.content },
                    file
                )

                for (sentence in sentences)
                    assertTrue(
                        sentence in refusals.first().problems(),
                        "$file: $sentence in " + refusals.first().problems()
                    )

                assertTrue(refusals.first().problems().size <= 16, file)
                assertEquals(
                    4,
                    job.events("stageStarted").count { it.stage == "prove" },
                    "$file: every answer that compiles is proved to the end, also one refused for its picture"
                )
                assertTrue(job.events("layoutSaved").isEmpty(), file)
                assertEquals("refusedByPicture", answerFile(app, job, 1).str("outcome"), file)
                val told = shownFaults(refusals.first().problems().map { Fault(shapeOfSentence(it), it) }).map { it.sentence }
                assertTrue(told.isNotEmpty() && sentences.all { it in told }, "$file: the repair tells the sentences of the picture rules: $told")
                told.forEach { reason -> assertTrue(". $reason" in scripted.inputs[1], "$file: the repair says: $reason") }
            }
        }
    }

    /**
     * The recorded answer that cuts the product at the bottom of the tall shape, with an opaque accent panel over the
     * skyscraper's picture added from row [y] for [h] rows. The picture is rows 8 to 11 of the skyscraper, so a panel
     * from row 8 covers all of it (rule 6) and shares no cell with the words, and a panel from row 7 covers all of it
     * and also lies over the legal line, which is in row 7.
     */
    private fun answerWithPanelOverSkyscraperPicture(y: Int, h: Int): String = Json.parseToJsonElement(
        answerText("owner-run-product-cut-to-a-strip")
    ).jsonObject.let { plan ->
        val layouts = plan.getValue("layouts").jsonObject
        val skyscraper = layouts.getValue("skyscraper").jsonObject
        val over = buildJsonObject {
            put("shape", "rect"); put("color", "accent"); put("opacity", 100); put("overPicture", true)
            put("area", buildJsonObject { put("x", 0); put("y", y); put("w", 12); put("h", h) })
        }
        val panels = JsonArray(skyscraper.getValue("panels").jsonArray + over)
        JsonObject(
            plan + ("layouts" to JsonObject(layouts + ("skyscraper" to JsonObject(skyscraper + ("panels" to panels)))))
        ).toString()
    }

    @Test
    fun `a panel over all of the picture that keeps off the words is put behind it by the studio, so that the answer is refused at the picture stage alone, and the correction is told`() = testApplication {
        // The studio corrects a panel that covers the picture before it judges the plan (PlanMend.kt): of the two
        // faults the answer had when it was recorded, the cover is gone and the cut is left.
        val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerWithPanelOverSkyscraperPicture(8, 4))) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val source = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")
        val job = app.awaitJob(
            client.startLayouts(
                GOLDEN,
                "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
            )
        )
        assertEquals(JobStatus.FAILED, job.status)
        val first = job.events("layoutRefused").first()
        assertEquals("picture", first.data!!.getValue("stage").jsonPrimitive.content)
        val problems = first.problems()
        assertFalse(problems.any { "picture: opaque panels over it cover" in it }, "the rule 6 sentence is mended away: $problems")
        assertEquals("tall picture (Half-page 300x600): the product is cut at the bottom (20% of its height is out of view); make the window taller", problems.first())
        assertTrue(problems.all { " picture (" in it }, "only sentences of the picture stage are left: $problems")
        assertEquals("refusedByPicture", answerFile(app, job, 1).str("outcome"))
        val mended = job.events("layoutMended").first()
        assertEquals(listOf("skyscraper" to "decorOverPicture"), mended.data!!.getValue("mends").jsonArray.map { it.jsonObject.let { mend -> mend.str("shape") to mend.str("kind") } })
    }

    @Test
    fun `an answer refused by the rules that the studio cannot correct is also judged by the picture rules, so that the refusal names both faults and the repair repeats the window ranges`() = testApplication {
        // The recorded answer cuts the product at the bottom of the tall shape; a panel over all of the skyscraper's
        // picture that also lies over the legal line adds a fault of the rules (rule 6) that the studio leaves to the
        // model, because it never moves a panel that shares a cell with the words.
        val text = answerWithPanelOverSkyscraperPicture(7, 5)
        val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(text)) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val source = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")
        val job = app.awaitJob(
            client.startLayouts(
                GOLDEN,
                "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
            )
        )
        assertEquals(JobStatus.FAILED, job.status)
        val first = job.events("layoutRefused").first()
        assertEquals("rules", first.data!!.getValue("stage").jsonPrimitive.content)
        assertTrue(job.events("layoutMended").isEmpty(), "the studio corrected nothing")
        val problems = first.problems()
        assertTrue(problems.any { "picture: opaque panels over it cover" in it }, "the rule 6 sentence: $problems")
        assertTrue(
            problems.any { it.startsWith("tall picture (Half-page 300x600): the product is cut at the bottom") },
            "the picture sentence of the other stage: $problems"
        )
        assertEquals("refusedByRules", answerFile(app, job, 1).str("outcome"))
        assertEquals(problems, answerFile(app, job, 1).getValue("problems").jsonArray.map { it.jsonPrimitive.content }, "the answer file holds the same sentences")
        assertTrue("Each shape named above keeps every product whole only when" in scripted.inputs[1], scripted.inputs[1])
        assertTrue("tall: a window keeps all of the product in view when its width in cells divided by its height in cells is between" in scripted.inputs[1], "the range of the shape that is cut")
    }

@Test
    fun `an answer of another family than the candidate's is refused at the concept stage together with the picture sentences, so that one repair mends both`() = testApplication {
        // The candidate of a new design is asked for the family of its concept (an arch design for a pack shot); the
        // recorded answer, with only its type changed, is another family.
        val text = Json.parseToJsonElement(answerText("owner-run-product-cut-to-a-strip")).jsonObject.let { plan -> JsonObject(plan + ("type" to JsonPrimitive("diagonal"))).toString() }
        val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(text)) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        val first = job.events("layoutRefused").first()
        assertEquals("concept", first.data!!.getValue("stage").jsonPrimitive.content)
        val problems = first.problems()
        assertTrue(
            problems.any { it.startsWith("type: is \"diagonal\"") },
            "the sentence of the concept stage: $problems"
        )
        assertTrue(
            "tall picture (Half-page 300x600): the product is cut at the bottom" in problems.joinToString("\n"),
            "the picture sentence of the other stage: $problems"
        )
        assertEquals("refusedByConcept", answerFile(app, job, 1).str("outcome"))
        assertEquals(
            problems,
            answerFile(app, job, 1).getValue("problems").jsonArray.map { it.jsonPrimitive.content },
            "the answer file holds the same sentences"
        )
    }

    @Test
    fun `the picture rules apply when no picture is sent, and the facts are stated without one`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText("owner-run-product-cut-to-a-strip"))) }
        val app = layoutApp(dir, scripted, extra = mapOf("GEMINI_LAYOUT_PICTURE" to " OFF "))
        // One photograph, as in the tests around it: a split product is judged where the engine draws it, which this
        // answer's cut no longer refuses (the next test).
        app.unsplit()
        application { studioModule(app) }
        val source = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")
        val job = app.awaitJob(
            client.startLayouts(
                GOLDEN,
                "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
            )
        )
        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(scripted.pictures.all { it.isEmpty() }, "no picture goes with any call")
        assertEquals(0, job.events("providerCall").first().number("pictures"))
        val input = scripted.inputs.first()
        assertTrue("product 1's photograph, 1254x1254 (not attached)." in input, input)
        assertTrue("It is a pack shot: the product stands on a plain light ground (#F4E5D7)" in input, input)
        assertFalse("attached as image" in input, input)
        assertEquals(
            List(4) { "picture" },
            job.events("layoutRefused").map { it.data!!.getValue("stage").jsonPrimitive.content }
        )
        assertEquals(0, answerFile(app, job, 1).getValue("pictures").jsonArray.size)
    }

    @Test
    fun `a product shown as a product and a backdrop is judged where the engine draws it, so the answer that cut it in its one photograph is not refused`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText("owner-run-product-cut-to-a-strip"))) }
        val app = layoutApp(dir.resolve("split-judged"), scripted)
        application { studioModule(app) }
        val source = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")
        val job = app.awaitJob(
            client.startLayouts(
                GOLDEN,
                "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
            )
        )
        assertEquals(JobStatus.SUCCEEDED, job.status)
        assertTrue(
            job.events("layoutRefused").none { it.data!!.getValue("stage").jsonPrimitive.content == "picture" },
            "the picture stage refuses nothing"
        )
    }

    @Test
    fun `the three real answers made for the scene campaign are refused at the picture stage when they are shown the pack shot, each with the sentences that say why`() {
        val expected = mapOf(
            "real-2026-12-06-picture-lead" to "tall picture (Half-page 300x600): the product is cut at the bottom (20% of its height is out of view)",
            "real-2026-12-06-word-lead" to "portrait picture (Portrait social 1080x1350): the product is drawn at 25.5% of the artboard; it needs at least 28%",
            "real-2026-12-06-color-frame" to "tall picture (Half-page 300x600): the product is cut at the bottom (11% of its height is out of view)"
        )
        for ((file, sentence) in expected) {
            testApplication {
                val scripted = ScriptedGemini { _, _, _ -> ok(replyWith(answerText(file))) }
                val app = layoutApp(dir.resolve("real-$file"), scripted)
                app.unsplit()
                application { studioModule(app) }
                val source = client.postJson(
                    "/api/campaigns/$GOLDEN/layouts",
                    "{\"plan\":" + recordedText("good-split-window") + "}"
                ).bodyAsText().obj().str("id")
                val job = app.awaitJob(
                    client.startLayouts(
                        GOLDEN,
                        "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}"
                    )
                )
                assertEquals(JobStatus.FAILED, job.status, file)
                assertEquals(
                    List(4) { "picture" },
                    job.events("layoutRefused").map { it.data!!.getValue("stage").jsonPrimitive.content },
                    file
                )
                assertTrue(
                    job.events("layoutRefused").first().problems().any { sentence in it },
                    "$file: " + job.events("layoutRefused").first().problems()
                )
            }
        }
    }

    private val liveBatch = mapOf(
        1 to "live-batch-arch-product-too-small-in-tall-and-portrait",
        2 to "live-batch-diagonal-panels-over-the-product-in-five-shapes",
        3 to "live-batch-orbit-product-too-small-in-tall-portrait-and-square"
    )

    private fun liveBatchText(file: String): String = Files.readString(
        Path.of("src/test/resources/layout-live-batch/$file.json")
    )

    /** The part of a request that holds the pictures: from the heading to the next one. */
    private fun picturesOf(request: String): String = request
        .substringAfter("PICTURES\n")
        .substringBefore("\n\nFORMATS, by shape")

    @Test
    fun `the three answers of the first live batch are judged again with the fit, and two are saved while one is refused`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> ok(replyWith(liveBatchText(liveBatch.getValue(candidateOf(input))))) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        // The arch answer was refused for its tall window (drawn at 18.3% of the story, under the floor of 20) and
        // repaired; the tall shape is the half-page alone now that the story is laid out as a square (StoryFrame.kt),
        // and once the fit has set zoom and focus the half-page draws the same window above the floor, so the arch
        // answer is saved at its first request.
        assertEquals(1 + 4 + 1, scripted.calls.get(), "one call for the arch and one for the orbit, which are saved; four for the diagonal, which is refused")
        val savedEvents = job.events("layoutSaved")
        assertEquals(setOf(1, 3), savedEvents.map { it.number("index") }.toSet())
        assertTrue(savedEvents.all { it.number("attempts") == 1 })
        val saved = savedEvents.first { it.number("index") == 3 }
        val refusals = job.events("layoutRefused").groupBy { it.number("index") }
        assertEquals(setOf(2), refusals.keys)

        for (list in refusals.values)
            assertEquals(
                List(4) { "picture" },
                list.map { it.data!!.getValue("stage").jsonPrimitive.content }
            )

        // The diagonal answer has five panels that lie over the product at every pair at the size floor (four of them
        // in the four shapes the fit changes, and the landscape panel, which the fit clears). Since the studio corrects
        // a panel over the picture before it judges the plan (PlanMend.kt), the four are put behind the photograph,
        // shape by shape, and a layoutMended event tells it; what is refused is what the studio does not correct: the
        // answer leaves a strip of the photograph between the background and a one-row panel in tall and in portrait,
        // which the rule for a thin leftover (R6a) says once for each of the two. Before the corrections the answer was
        // refused for six sentences: the two strips and the four panels over the product.
        val diagonal = refusals.getValue(2).first().problems()
        val diagonalMends = job
            .events("layoutMended")
            .first { it.number("index") == 2 }
            .data!!
            .getValue("mends")
            .jsonArray
            .map { it.jsonObject }
        assertEquals(
            listOf("skyscraper", "tall", "portrait", "square"),
            diagonalMends.map { it.str("shape") },
            "the studio puts the four panels that lie over the product behind the photograph"
        )
        assertEquals(setOf("decorOverPicture"), diagonalMends.map { it.str("kind") }.toSet())
        assertEquals(2, diagonal.size, diagonal.toString())
        assertEquals(0, diagonal.count { " it covers " in it }, diagonal.toString())
        assertEquals(listOf("tall", "portrait"), diagonal.filter { " thin shows between " in it }.map { it.substringBefore(" ") }, diagonal.toString())
        assertTrue(diagonal.filter { " thin shows between " in it }.all { it.endsWith("; a slantUp or slantDown slants only its top edge: for a block that lies above the photograph use cornerTopLeft or cornerTopRight instead, and for one below it lay the slant, or a cornerBottomLeft or cornerBottomRight, inside the photograph's last rows") }, diagonal.toString())

        // The answer file keeps the model's text as it was written, and says which shapes the studio fitted.
        val arch = answerFile(app, job, 1)
        assertEquals(liveBatchText(liveBatch.getValue(1)).trim(), arch.str("answer").trim())
        assertEquals(
            listOf("skyscraper", "tall", "portrait", "square", "landscape"),
            arch.getValue("fitted").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("accepted", arch.str("outcome"))
        assertEquals("accepted", answerFile(app, job, 3).str("outcome"))
        assertEquals(5, answerFile(app, job, 3).getValue("fitted").jsonArray.size)

        // The arch answer is saved at its first request, so it has no repair. The diagonal answer's repair names the
        // two shapes with a thin strip (tall, portrait); its four panels over the product were put behind the picture
        // by the studio, and the landscape panel is cleared by the fit.
        val inputs = scripted.inputs
        assertTrue(inputs.none { candidateOf(it) == 1 && isRepair(it) }, "the arch answer needed no repair")
        val fittedLine = "The studio set zoom and focus of the photograph in skyscraper, tall, portrait, square and landscape; change the windows, not zoom or focus."
        assertFalse(
            fittedLine in inputs.first { candidateOf(it) == 1 && !isRepair(it) },
            "the first request says nothing of a fit that has not happened"
        )
        val diagonalRepair = inputs.first { candidateOf(it) == 2 && isRepair(it) }

        // The repair of the diagonal answer names the two shapes with a strip, and no other: the four panels over the
        // product were corrected and the landscape panel cleared by the fit. It tells the corrections.
        for (shape in listOf("tall", "portrait"))
            assertTrue("$shape: the smallest window that draws the product" in diagonalRepair.substringAfter("The smallest window of each shape named above"), shape)

        for (shape in listOf("skyscraper", "square", "landscape"))
            assertFalse("$shape: the smallest window" in diagonalRepair.substringAfter("The smallest window of each shape named above"), "$shape was not refused")

        assertTrue("now lies behind the picture" in diagonalRepair, "the repair tells the corrections the studio made")
        assertFalse(isRepair(inputs.first { candidateOf(it) == 3 }), "the orbit answer needed no repair")

        // What is stored is the fitted plan: the zoom and focus the studio chose, not the answer's own.
        val layoutId = saved.data!!.getValue("layoutId").jsonPrimitive.content
        val found = app.layouts.lookup(layoutId) as LayoutLookup.Found
        val picture = checkNotNull(found.accepted.plan.layouts.portrait.picture)
        assertEquals(PictureFocus.BOTTOM to 130, picture.focus to picture.zoom)
        assertEquals(PictureFocus.BOTTOM to 100, checkNotNull(assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(liveBatchText(liveBatch.getValue(3)))).value.layouts.portrait.picture).let { it.focus to it.zoom }, "the answer said bottom and 100")
    }

    @Test
    fun `the pictures of a request tell the smallest window of each shape and that the studio fits the photograph`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        // Recorded once on 2026-12-06 (PROMPT_VERSION 4). Before it each shape had its proportion sentence only and
        // there was no sentence about the fit; the diff of this section against the version 3 request of the live batch
        // is: five lines added, "The smallest window ..." one for each shape, and the last line of the first picture,
        // "The studio sets zoom and focus itself ...".
        assertEquals(
            withContext(Dispatchers.IO) { Files.readString(Path.of("src/test/resources/layout-prompts/pictures-golden.txt")) },
            picturesOf(scripted.inputs.single())
        )
    }
}
