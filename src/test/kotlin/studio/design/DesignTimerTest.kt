package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.studio.design.layout.FIRST_DESIGN_GRACE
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
import kotlinx.coroutines.test.testTimeSource

/**
 * The clock that stops a production's candidates, on virtual time: the real budget (150 s) and grace (25 s), with no
 * wait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DesignTimerTest {
    private val budget = PRODUCTION_DESIGN_BUDGET
    private val grace = FIRST_DESIGN_GRACE

    /** The virtual time at which the timer completes each stop, with the first design saved at [savedAt] (or never). */
    private fun TestScope.stops(savedAt: Duration?): Pair<Long, Long> {
        val firstSaved = CompletableDeferred<Unit>()
        val stopAsking = CompletableDeferred<Unit>()
        val outOfTime = CompletableDeferred<Unit>()
        var stoppedAt = -1L
        var outAt = -1L
        launch { dueByClock(budget, grace, DesignDue(firstSaved, stopAsking, outOfTime), testTimeSource) }
        launch { stopAsking.await(); stoppedAt = currentTime }
        launch { outOfTime.await(); outAt = currentTime }

        if (savedAt != null)
            launch {
                delay(savedAt)
                firstSaved.complete(Unit)
            }

        testScheduler.advanceUntilIdle()
        return stoppedAt to outAt
    }

    @Test
    fun `a design saved at 10 s stops the candidates at 35 s and the looks at 150 s`() = runTest {
        assertEquals(35.seconds.inWholeMilliseconds to 150.seconds.inWholeMilliseconds, stops(10.seconds))
    }

    @Test
    fun `with no design saved both stops come at the end of the budget`() = runTest {
        assertEquals(150.seconds.inWholeMilliseconds to 150.seconds.inWholeMilliseconds, stops(null))
    }

    @Test
    fun `a design saved at 140 s gives the candidates only the time that is left`() = runTest {
        assertEquals(150.seconds.inWholeMilliseconds to 150.seconds.inWholeMilliseconds, stops(140.seconds))
    }
}
