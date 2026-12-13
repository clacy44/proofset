package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.studio.design.layout.LAST_CALL_LANDING
import io.github.clacy44.creative.studio.design.layout.PRODUCTION_DESIGN_BUDGET
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/**
 * The clock that stops a production's candidates, on virtual time: the real budget (150 s) and landing (30 s), with no
 * wait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DesignTimerTest {
    private val budget = PRODUCTION_DESIGN_BUDGET
    private val landing = LAST_CALL_LANDING

    /**
     * The virtual time, in milliseconds, at which the timer completes each of its three stops (no new calls, stop
     * asking, out of time), with the first design saved at [savedAt] (or never).
     */
    private fun TestScope.stops(savedAt: Duration?): List<Long> {
        val firstSaved = CompletableDeferred<Unit>()
        val noNewCalls = CompletableDeferred<Unit>()
        val stopAsking = CompletableDeferred<Unit>()
        val outOfTime = CompletableDeferred<Unit>()
        val at = mutableMapOf<String, Long>()

        launch { dueByClock(budget, landing, DesignDue(firstSaved, noNewCalls, stopAsking, outOfTime)) }
        launch { noNewCalls.await(); at["noNewCalls"] = currentTime }
        launch { stopAsking.await(); at["stopAsking"] = currentTime }
        launch { outOfTime.await(); at["outOfTime"] = currentTime }

        if (savedAt != null)
            launch {
                delay(savedAt)
                firstSaved.complete(Unit)
            }

        testScheduler.advanceUntilIdle()

        return listOf("noNewCalls", "stopAsking", "outOfTime").map { at.getValue(it) }
    }

    private fun seconds(vararg values: Int): List<Long> = values.map { it.seconds.inWholeMilliseconds }

    @Test
    fun `a design saved at 10 s does not stop its siblings and every stop comes at the end of the budget`() = runTest {
        assertEquals(seconds(150, 150, 150), stops(10.seconds))
    }

    @Test
    fun `with no design saved no new call is started at 150 s and the calls on their way are abandoned at 180 s`() = runTest {
        assertEquals(seconds(150, 180, 180), stops(null))
    }

    @Test
    fun `a design saved at 140 s ends the production at the end of the budget`() = runTest {
        assertEquals(seconds(150, 150, 150), stops(140.seconds))
    }

    @Test
    fun `a design saved at 160 s, when none was saved by the budget, ends the landing at once`() = runTest {
        assertEquals(seconds(150, 160, 160), stops(160.seconds))
    }

    @Test
    fun `a design saved after the landing changes nothing`() = runTest {
        assertEquals(seconds(150, 180, 180), stops(185.seconds))
    }

    @Test
    fun `the budget is 150 s and the landing is 30 s`() {
        assertEquals(150, budget.inWholeSeconds)
        assertEquals(30, landing.inWholeSeconds)
    }
}
