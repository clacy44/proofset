package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.geminiCastSchema
import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastAnswer
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastRules
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castCells
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The words that only the likeness text of a second request holds. */
private const val LIKENESS_OPENING = "This layout has the same arrangement as layout"

/** What a design that is asked again, and the production it belongs to, came to. */
private class Reasked(
    val job: Job,
    val scripted: ScriptedGemini,
    val notes: Map<Int, String?>,
    val ends: Map<Int, LineEnd>,
    val repairs: List<Int>
)

/**
 * A production of three designs asked for as art directions over a scripted cast, with every answer scripted over the real Gemini writer so that no call leaves the process: the studio compares the
 * layouts as they are built, asks a design that is the same arrangement as another once more, and tells the card of one that stays so.
 */
@Tag("slow")
class ArrangementReaskTest {
    @TempDir
    lateinit var dir: Path

    private fun castText(answer: CastAnswer): String = studioJson.encodeToString(CastAnswer.serializer(), answer)

    private fun cellOf(light: Set<Role>, style: Style, skeleton: Skeleton, end: LineEnd, upright: UprightSide, reason: String): CastCell {
        val grid = cellGridOf(style, null, light)
        val riders = if (skeleton in splitSkeletons) grid.riders.first().toList() else emptyList()

        return CastCell(style, skeleton, riders, grid.groundsFor(skeleton).first(), end, upright, grid.contrasts.last(), reason)
    }

    private fun answerOf(number: Int, picked: CandidateCell, light: Set<Role>, at: PhotoPosition? = null): DirectedAnswer {
        val cell = if (at == null) picked.cell else picked.cell.copy(position = at)

        return DirectedAnswer("Design $number", "A layout of the test, number $number.", directionOfCell(picked.style, null, cell, light))
    }

    /**
     * One production whose three designs are cast at [places] (photograph end and upright of each), where the second request of a design is answered by [again] (a design's number to
     * its reply, or an error) and the first request of design [refusedFirst] is refused that many times before it is answered.
     */
    private suspend fun StudioTestApplication.produce(
        places: List<Pair<LineEnd, UprightSide>>,
        again: (Int, CandidateCell, Set<Role>) -> HttpReply,
        refusals: Map<Int, Int> = emptyMap()
    ): Reasked {
        var light: Set<Role> = emptySet()
        var picks: List<CandidateCell> = emptyList()
        val asked = java.util.concurrent.ConcurrentHashMap<Int, Int>()
        val scripted = ScriptedGemini { _, input, body ->
            val number = places.indices.map { it + 1 }.firstOrNull { "CANDIDATE $it OF" in input }

            when {
                body.getValue("response_format").jsonObject.getValue("schema").jsonObject == geminiCastSchema() -> modelReply(castText(castOf(light, places)))
                number != null && LIKENESS_OPENING in input -> again(number, picks[number - 1], light)
                number != null && asked.merge(number, 1, Int::plus)!! <= (refusals[number] ?: 0) -> modelReply("not an art direction")
                number != null -> {
                    // A design that was refused is answered last, after the others have passed, so that it is the later one.
                    if (number in refusals)
                        delay(8000)

                    modelReply(encodeDirected(answerOf(number, picks[number - 1], light)))
                }
                else -> modelReply("not an art direction")
            }
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed", LAYOUT_CAST_SETTING to "model"))
        light = lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(GOLDEN).brandId).tokens)
        picks = castCells(castOf(light, places), CastRules(places.size, null, null, 0, light, campaignId = GOLDEN, defaulted = false)).picks.map { it.cell }
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":${places.size}}"))
        val found = job.events("layoutSaved").map { saved ->
            val number = saved.data!!.getValue("index").jsonPrimitive.content.toInt()

            number to (app.layouts.lookup(saved.data.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found)
        }
        val repairs = scripted.inputs.filter { LIKENESS_OPENING in it }.mapNotNull { text -> places.indices.map { it + 1 }.firstOrNull { "CANDIDATE $it OF" in text } }

        return Reasked(
            job = job,
            scripted = scripted,
            notes = found.associate { (number, one) -> number to one.layout.provenance.arrangementNote },
            ends = found.associate { (number, one) -> number to checkNotNull(one.accepted.plan.direction).photo.end },
            repairs = repairs
        )
    }

    private fun castOf(light: Set<Role>, places: List<Pair<LineEnd, UprightSide>>) = CastAnswer(
        listOf(
            cellOf(light, Style.PHOTO_LED, Skeleton.FULL_TINTED, places[0].first, places[0].second, "The photograph fills the frame."),
            cellOf(light, Style.BOLD, Skeleton.SPLIT_STRAIGHT, places.getOrElse(1) { places[0] }.first, places.getOrElse(1) { places[0] }.second, "Paint across a red field."),
            cellOf(light, Style.GEOMETRIC, Skeleton.SPLIT_DIAGONAL, places.getOrElse(2) { places[0] }.first, places.getOrElse(2) { places[0] }.second, "A steep cut.")
        ).take(places.size)
    )

    private val sameEnd = listOf(LineEnd.START to UprightSide.BOTTOM, LineEnd.START to UprightSide.TOP)
    private val apart = listOf(LineEnd.START to UprightSide.BOTTOM, LineEnd.END to UprightSide.TOP)
    private val sameAgain: (Int, CandidateCell, Set<Role>) -> HttpReply = { number, picked, light ->
        modelReply(encodeDirected(answerOf(number, picked, light)))
    }
    private val elsewhere: (Int, CandidateCell, Set<Role>) -> HttpReply = { number, picked, light ->
        modelReply(encodeDirected(answerOf(number, picked, light, PhotoPosition(LineEnd.END, UprightSide.TOP))))
    }

    private fun describe(run: Reasked) =
        "calls ${run.scripted.calls.get()}, repairs ${run.repairs}, notes ${run.notes}, ends ${run.ends}, status ${run.job.status}, warnings ${run.job.events("warning").map { it.message }}"

    @Test
    fun `two designs of one arrangement are one request apart, and the one that passed later is asked again once and replaced by a design that is not the same`() = testApplication {
        val run = produce(sameEnd, elsewhere)

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertEquals(2, run.job.events("layoutSaved").size, describe(run))
        assertEquals(1, run.repairs.size, describe(run))
        assertEquals(4, run.scripted.calls.get(), describe(run))
        assertEquals(setOf(null), run.notes.values.toSet(), describe(run))
        assertEquals(LineEnd.END, run.ends.getValue(run.repairs.single()), describe(run))
    }

    @Test
    fun `a design that is still the same arrangement after the second request is kept as it first passed, with the sentence for its card, and costs one call`() = testApplication {
        val run = produce(sameEnd, sameAgain)

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertEquals(2, run.job.events("layoutSaved").size, describe(run))
        assertEquals(1, run.repairs.size, describe(run))
        assertEquals(4, run.scripted.calls.get(), describe(run))
        assertEquals(1, run.notes.values.count { it != null }, describe(run))
        assertTrue(checkNotNull(run.notes[run.repairs.single()]).contains("has the same arrangement as"), describe(run))
        assertEquals(LineEnd.START, run.ends.getValue(2), describe(run))
    }

    @Test
    fun `designs that are not the same arrangement are not asked again and carry no sentence`() = testApplication {
        val run = produce(apart, elsewhere)

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertEquals(emptyList(), run.repairs, describe(run))
        assertEquals(3, run.scripted.calls.get(), describe(run))
        assertEquals(setOf(null), run.notes.values.toSet(), describe(run))
    }

    @Test
    fun `a design whose second request fails is kept as it passed and the production finishes as it would without a second request`() = testApplication {
        val run = produce(sameEnd, { _, _, _ -> HttpReply(500, "{}") })

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertEquals(2, run.job.events("layoutSaved").size, describe(run))
        assertEquals(1, run.repairs.distinct().size, describe(run))
        assertEquals(1, run.notes.values.count { it != null }, describe(run))
        assertTrue(run.job.events("warning").none { "was not made" in it.message }, describe(run))
    }

    @Test
    fun `a design that passes at its last call has none left for a second request, so it is kept with the sentence for its card`() = testApplication {
        val run = produce(sameEnd, elsewhere, refusals = mapOf(2 to 3))

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertEquals(emptyList(), run.repairs, describe(run))
        assertEquals(1, run.notes.values.count { it != null }, describe(run))
        assertNull(run.notes[1], describe(run))
        assertTrue(run.notes[2] != null, describe(run))
    }

    @Test
    fun `three designs of one arrangement never send more than the sixteen calls of a production`() = testApplication {
        val run = produce(listOf(LineEnd.START to UprightSide.BOTTOM, LineEnd.START to UprightSide.TOP, LineEnd.START to UprightSide.TOP), sameAgain)

        assertEquals(JobStatus.SUCCEEDED, run.job.status, describe(run))
        assertTrue(run.scripted.calls.get() <= 16, describe(run))
        assertTrue(run.repairs.size <= 3 && run.repairs.groupBy { it }.values.all { it.size == 1 }, describe(run))
    }
}
