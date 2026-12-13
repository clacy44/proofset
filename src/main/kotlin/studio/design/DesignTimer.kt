package io.github.clacy44.creative.studio.design

import kotlin.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a production's stopping timer waits for (the first saved design) and completes (the three stops): [noNewCalls]
 * when the budget is over, [stopAsking] and [outOfTime] when the calls on their way are abandoned.
 */
internal class DesignDue(
    val firstSaved: Deferred<Unit>,
    val noNewCalls: CompletableDeferred<Unit>,
    val stopAsking: CompletableDeferred<Unit>,
    val outOfTime: CompletableDeferred<Unit>
)

/**
 * Tells a production's candidates to stop, counted from the start of this function: at the end of the [budget] no call
 * of any kind is started (noNewCalls). A design saved by then ends the production there: the calls on their way are
 * abandoned (stopAsking, and outOfTime for the looks). When none is saved, the calls on their way may still come back
 * for [landing], and the first design saved in that time ends it at once.
 */
internal suspend fun dueByClock(
    budget: Duration,
    landing: Duration,
    due: DesignDue
) {
    delay(budget)
    due.noNewCalls.complete(Unit)

    if (!due.firstSaved.isCompleted)
        withTimeoutOrNull(landing) { due.firstSaved.await() }

    due.stopAsking.complete(Unit)
    due.outOfTime.complete(Unit)
}
