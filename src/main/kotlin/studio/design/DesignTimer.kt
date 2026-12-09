package io.github.clacy44.creative.studio.design

import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** What a production's stopping timer waits for (the first saved design) and completes (the two stops). */
internal class DesignDue(
    val firstSaved: Deferred<Unit>,
    val stopAsking: CompletableDeferred<Unit>,
    val outOfTime: CompletableDeferred<Unit>
)

/**
 * Tells a production's candidates to stop: those that have not passed the checks [grace] after the first design is
 * saved (or at the end of the [budget] when none is), and the looks too at the end of the [budget], counted from the
 * start of this function on the [clock].
 */
internal suspend fun dueByClock(
    budget: Duration,
    grace: Duration,
    due: DesignDue,
    clock: TimeSource = TimeSource.Monotonic
) {
    val started = clock.markNow()
    val firstSaved = withTimeoutOrNull(budget) { due.firstSaved.await() }

    if (firstSaved != null)
        delay(minOf(grace, budget - started.elapsedNow()))

    due.stopAsking.complete(Unit)
    delay(budget - started.elapsedNow())
    due.outOfTime.complete(Unit)
}
