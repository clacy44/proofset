package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.ok
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The answers of the first live batch, by candidate: the arch, the diagonal and the orbit (src/test/resources/layout-live-batch). */
private val batch = mapOf(
    1 to "live-batch-arch-product-too-small-in-tall-and-portrait",
    2 to "live-batch-diagonal-panels-over-the-product-in-five-shapes",
    3 to "live-batch-orbit-product-too-small-in-tall-portrait-and-square"
)

/** The cell of the square's grid where the third answer's badge is put over the product, and the shape it is put in. */
private const val BADGE_X = 5

private const val BADGE_Y = 1

/**
 * A badge the answer puts over the product: the studio moves it to another corner of the picture's window, or leaves it
 * out where no corner clears the product, before any word goes back to the writer, so the answer is saved at its first request
 * and the move is told as a mend of the square. With the picture mends off for that answer the same text is refused for the sentence.
 */
@Tag("slow")
class CornerJudgedTest {
    @TempDir
    lateinit var dir: Path

    private fun textOf(file: String): String = Files.readString(Path.of("src/test/resources/layout-live-batch/${file}.json"))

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

    /** The orbit answer with a circle badge of two cells by two at the cell ([BADGE_X], [BADGE_Y]) of the square. */
    private fun orbitWithBadge(): String {
        val root = Json.parseToJsonElement(textOf(batch.getValue(3))).jsonObject
        val badge = buildJsonObject {
            put("area", buildJsonObject { put("x", BADGE_X); put("y", BADGE_Y); put("w", 2); put("h", 2) })
            put("shape", "circle")
            put("color", "primary")
            put("tilt", 0)
        }
        val layouts = root.getValue("layouts").jsonObject
        val changed = JsonObject(layouts.mapValues { (name, layout) -> if (name == "square") JsonObject(layout.jsonObject + ("badge" to badge)) else layout })

        return JsonObject(root + ("layouts" to changed)).toString()
    }

    private fun scripted(): ScriptedGemini {
        val orbit = orbitWithBadge()

        return ScriptedGemini { _, input, _ -> ok(replyWith(if (candidateOf(input) == 3) orbit else textOf(batch.getValue(candidateOf(input))))) }
    }

    private fun StudioApp.picturesOffForTheBadgeAnswer() {
        val own = layoutDesign.corrections
        layoutDesign.corrections = Corrections(
            plan = own.plan,
            pictures = { accepted, formats, content, tokens, fonts, shown ->
                if (accepted.plan.layouts.square.badge?.area?.let { it.x == BADGE_X && it.y == BADGE_Y } == true) null
                else mendPictures(accepted, formats, content, tokens, fonts, shown)
            },
            fill = own.fill,
            airy = own.airy,
            smallHeadline = own.smallHeadline,
            stance = own.stance,
            lawWords = own.lawWords,
            fullClear = own.fullClear
        )
    }

    private fun Job.mendsOf(index: Int): List<Pair<String, String>> = events("layoutMended")
        .filter { it.number("index") == index }
        .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
        .map { it.str("shape") to it.str("kind") }

    @Test
    fun `an answer that puts the badge over the product is saved at its first request, the studio having moved the badge`() = testApplication {
        val scripted = scripted()
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get(), "one call for each answer: the badge is not the writer's to move")
        assertEquals(emptyList(), job.events("layoutRefused"))
        assertEquals(setOf(1, 2, 3), job.events("layoutSaved").map { it.number("index") }.toSet())
        assertTrue(job.events("layoutSaved").all { it.number("attempts") == 1 })
        assertEquals(listOf("square" to "badgeMoved"), job.mendsOf(3).filter { (_, kind) -> kind.startsWith("badge") })
    }

    @Test
    fun `the same answer is refused for the badge over the product when the studio's picture mends are off for it`() = testApplication {
        val scripted = scripted()
        val app = layoutApp(dir, scripted)
        app.unsplit()
        app.picturesOffForTheBadgeAnswer()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        val sentences = job.events("layoutRefused").filter { it.number("index") == 3 }.flatMap { it.problems() }

        assertTrue(scripted.calls.get() > 3, "the refusal is repaired by the model, which the badge is not its fault")
        assertTrue(sentences.any { "square badge (" in it && " covers " in it && "of the product" in it }, "refused for the badge over the product: ${sentences}")
    }
}
