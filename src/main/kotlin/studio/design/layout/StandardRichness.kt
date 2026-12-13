package io.github.clacy44.creative.studio.design.layout

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The richness of the standard design of each plan type that a job has scored: the same for every candidate of that
 * type in the job (same sizes, words, tokens and fonts), so it is scored once and the other candidates read it.
 */
internal class StandardRichness {
    private val lock = Mutex()
    private val known = mutableMapOf<String, Double>()

    /**
     * The standard richness of [planType]: the one already scored, else what [score] returns, which is then kept. Two
     * candidates that ask at once for the same type wait for one scoring.
     */
    suspend fun of(planType: String, score: suspend () -> Double): Double = lock.withLock {
        known.getOrPut(planType) { score() }
    }
}
