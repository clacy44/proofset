package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.madeFor
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.layout.stanceAnswer
import io.github.clacy44.creative.studio.design.layout.twinCampaign
import io.github.clacy44.creative.studio.design.layout.whyNot
import io.github.clacy44.creative.studio.design.layout.withoutFill
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** A design that looks like one made earlier for the campaign is never lost to the likeness, whether or not a call may follow. */
@Tag("slow")
class VarietyBudgetTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `an answer that lands when no new call may start and looks like a design made earlier is saved as alike, with no repair asked`() = testApplication {
        val producing = AtomicInteger()
        val asked = AtomicInteger()
        val allAsked = CompletableDeferred<Unit>()
        val budgetOver = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ ->
            if (producing.get() == 0)
                stanceAnswer(input)
            else {
                if (asked.incrementAndGet() == 3)
                    allAsked.complete(Unit)

                if (candidateOf(input) == 1) {
                    budgetOver.await()
                    stanceAnswer(input)
                } else
                    awaitCancellation()
            }
        }
        val app = designApp(dir, scripted)
        app.layoutDesign.corrections = Corrections().withoutFill()
        // Only noNewCalls is complete while the call of candidate 1 comes back; the other two stops follow its save.
        app.layoutDesign.productionTimer = { due ->
            allAsked.await()
            due.noNewCalls.complete(Unit)
            budgetOver.complete(Unit)
            due.firstSaved.await()
            due.stopAsking.complete(Unit)
            due.outOfTime.complete(Unit)
        }
        application { studioModule(app) }
        app.unsplit()

        val earlier = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, earlier.status, whyNot(earlier))
        val twin = app.twinCampaign()
        app.madeFor(earlier.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content, twin)
        app.asAi(twin)
        producing.set(1)
        val calls = scripted.calls.get()

        val job = app.awaitJob(client.startedProduction(twin))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get() - calls, "no call was started after the budget was over, and no repair was asked")
        assertTrue(job.events("layoutRefused").isEmpty(), whyNot(job))
        val saved = job.events("layoutSaved").single()

        assertEquals(1, saved.number("index"))
        assertEquals(1, saved.number("attempts"))
        assertTrue(saved.data!!.getValue("alikeEarlier").jsonPrimitive.boolean, "it looks like the design made earlier, and is saved as it is")
    }
}
