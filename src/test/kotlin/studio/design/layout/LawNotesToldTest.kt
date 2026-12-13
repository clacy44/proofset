package io.github.clacy44.creative.studio.design.layout

import kotlin.test.Test
import kotlin.test.assertEquals

/** What the job must tell of the laws' notes: every note, word for word or by the sentence that stands for it. */
class LawNotesToldTest {
    private val dots = "The tall format draws the dots at the top right corner: no place along the seam keeps them clear."
    private val button = "The tall gives the button the other color: it is the color of the ground it sits on."
    private val split = "At 1080x1920 the tall format draws the dots at the top right corner; at the other tall sizes it draws the dots at the bottom left corner."

    @Test
    fun `a note told word for word, and a note told by the sentence of its class and device, are told`() {
        assertEquals(emptyList(), untoldNotes(listOf(dots, button), listOf(dots, button)))
        assertEquals(emptyList(), untoldNotes(listOf(dots, button), listOf(split, button)))
        assertEquals(emptyList(), untoldNotes(listOf(dots), listOf("tall: rider 2, the dots, was taken out because it lay under the words.")))
    }

    @Test
    fun `control, a note that is removed from the told ones, or told for another class or another device, is untold`() {
        assertEquals(listOf(dots), untoldNotes(listOf(dots, button), listOf(button)))
        assertEquals(listOf(button), untoldNotes(listOf(dots, button), listOf(split)))
        assertEquals(listOf(dots), untoldNotes(listOf(dots), listOf(split.replace("tall", "wide"))))
        assertEquals(listOf(dots), untoldNotes(listOf(dots), listOf(split.replace("dots", "band"))))
    }

    @Test
    fun `the stroke is the swath's, and a class with no noun is read`() {
        val note = "The square leaves out the stroke of the swath at the top left corner: no place holds it."

        assertEquals(emptyList(), untoldNotes(listOf(note), listOf("The square draws the swath at the bottom right corner.")))
        assertEquals(listOf(note), untoldNotes(listOf(note), listOf("The square draws the dots at the bottom right corner.")))
    }
}
