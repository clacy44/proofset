package io.github.clacy44.creative.pipeline.template.plan.proof

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProofNotesTest {
    private fun told(count: Int): List<String> = (1..count).map { "At $it of 17 sizes: told $it." }

    private fun builds(count: Int): List<String> = (1..count).map { "Square social 1080×1080 (square, en, campaign copy): build note $it" }

    @Test
    fun `sentences told once a design never pass the limit of notes, and the builds keep places of their own`() {
        val notes = proofNotes(told(12), builds(6))

        assertEquals(MAX_PROOF_NOTES, notes.size, notes.toString())
        assertEquals(MIN_BUILD_NOTES, notes.count { "build note" in it }, notes.toString())
    }

    @Test
    fun `what is cut from the sentences told once is cut from their end and counted in one last sentence of them`() {
        val once = told(12)
        val notes = proofNotes(once, builds(6))
        val counted = notes.single { it.startsWith("And ") }
        val shown = notes.filter { it in once }

        assertEquals(once.take(shown.size), shown, "the first are kept, in order")
        assertEquals("And ${once.size - shown.size} more sentences told once for the design are not shown here.", counted)
        assertTrue(notes.indexOf(counted) == shown.size, "the count follows the sentences it counts")
    }

    @Test
    fun `a design with few sentences told once keeps them all and leaves the rest of the room to its builds`() {
        val notes = proofNotes(told(2), builds(20))

        assertEquals(MAX_PROOF_NOTES, notes.size)
        assertEquals(told(2), notes.take(2))
        assertTrue(notes.none { it.startsWith("And ") })
    }

    @Test
    fun `builds with fewer notes than the places kept for them are all told, and nothing counts a cut that was not made`() {
        val notes = proofNotes(told(10), builds(1))

        assertEquals(MAX_PROOF_NOTES, notes.size, notes.toString())
        assertEquals(1, notes.count { "build note" in it })
        assertEquals(1, notes.count { it.startsWith("And ") })
        assertEquals(told(9) + builds(1), proofNotes(told(9), builds(1)), "nine sentences and one build note fit, and nothing is cut")
    }

    @Test
    fun `a plate sentence is counted over the sizes of the campaign's own copy, and one that only the copy at the limits earns is told apart`() {
        val told = plateSentences(
            carried = mapOf("The plate is held away." to setOf("a", "b")),
            atLimits = mapOf("The plate is held away." to setOf("b", "c"), "The plate is kept off the product." to setOf("d")),
            sizes = 17
        )

        assertEquals(
            listOf(
                "At 2 of 17 sizes: The plate is held away.",
                "At 1 of 17 sizes with copy at the limits: The plate is held away.",
                "At 1 of 17 sizes with copy at the limits: The plate is kept off the product."
            ),
            told
        )
        assertEquals(listOf("At 1 of 17 sizes: The plate is held away."), plateSentences(mapOf("The plate is held away." to setOf("a")), mapOf("The plate is held away." to setOf("a")), 17))
    }
}
