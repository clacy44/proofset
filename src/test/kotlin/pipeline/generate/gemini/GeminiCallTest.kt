package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.generate.providerError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

/** The sentences of a text call that fails in a way that is not the provider's reply, and of one that is too slow. */
class GeminiCallTest {
    @Test
    fun `a failure that is not a failed reply is told by a fixed sentence, with none of its text`() {
        val bug = GeminiOutcome.NotAsked(IllegalStateException("secret detail"))
        assertNull(bug.summary)
        assertEquals("Gemini could not be asked", COULD_NOT_BE_ASKED)
        // A failure that carries what a person may be told (a reply that could not be read) is told by that.
        val told = GeminiOutcome.NotAsked(providerError("secret detail", "Gemini sent a reply that could not be read"))
        assertEquals("Gemini sent a reply that could not be read", told.summary)
    }

    @Test
    fun `a call that outlasts its time is told as no answer in time, with whole seconds`() {
        assertEquals("Gemini did not answer in 1 s", timedOutSentence(1.seconds))
    }
}
