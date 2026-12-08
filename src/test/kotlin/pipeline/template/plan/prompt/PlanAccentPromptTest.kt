package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.workedExampleFor
import io.github.clacy44.creative.pipeline.template.plan.workedPlanFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.serializer

/** What the model is told about the headline accent, by content, so that it does not depend on the recorded texts. */
class PlanAccentPromptTest {
    private val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens)

    private fun brief(revises: String? = null) = PlanBrief(
        brandName = "MigaSol", voice = "Warm and plain", tokens = migasol.tokens, message = "Make mornings golden", cta = "Find a store", eyebrow = "New in Mexico",
        legalRequired = true, products = listOf(PlanProduct("Hot Cake Mix", "Classic pancake mix")), audience = "Families", region = "Mexico",
        languages = listOf("en", "es-MX"), formats = builtInFormats(), concept = if (revises == null) concepts[0] else null, revises = revises,
        number = 1, of = 3, example = if (revises == null) compactPlanText(workedPlanFor(concepts[0])!!) else null, exampleKind = workedExampleFor(concepts[0])!!.kind
    )

    private val standing = "headlineAccent: one of \"none\", \"firstLine\", \"lastLine\". It sets one line of the headline in the brand's accent color, " +
        "or in its secondary color where the accent does not stand out, and the rest in the color of the words, in every size: \"firstLine\" the first line, \"lastLine\" the last. " +
        "The studio breaks the headline into lines for each size and language, so you choose the line and never the words. The headline is drawn in one color where it fits on one line, " +
        "and where neither color stands out against what the words sit on. Write \"none\" for a headline in one color."

    private val composition = "- Set one line of the headline in a second brand color (headlineAccent \"lastLine\" or \"firstLine\"); it is the strongest device of type. " +
        "The accent color shows on words that sit on a dark color, such as a dark primary or ink, and the secondary color where the words sit on a light surface and the accent is light too. " +
        "On words that sit on accent, write \"none\"."

    @Test
    fun `the version of the instructions is 6, the one that added the headline accent`() {
        assertEquals(18, PROMPT_VERSION)
    }

    @Test
    fun `the standing instructions say the three words, the two colors and the one line rule, straight after the badge and before the rules`() {
        val lines = planSystemPrompt().lines()
        val at = lines.indexOf(standing)
        assertTrue(at > 0, "the standing sentence is a line of the instructions")
        assertTrue(lines[at - 1].startsWith("  badge: "), "it follows the badge line")
        assertEquals("", lines[at + 1])
        assertTrue(lines[at + 2].startsWith("THE RULES."))
        val words = serializer<HeadlineAccent>().descriptor.let { d -> (0 until d.elementsCount).map { d.getElementName(it) } }
        assertEquals(listOf("none", "firstLine", "lastLine"), words)
        assertTrue(words.all { "\"" + it + "\"" in standing })
        assertTrue(
            "in the brand's accent color, or in its secondary color where the accent does not stand out" in standing
        )
    }

    @Test
    fun `the composition guidance names the device before its last line, which stays the one about panels`() {
        val lines = planSystemPrompt().lines()
        assertEquals(
            "- Use three to six panels, one or two of them marks for texture; each one must earn its place.",
            lines.last()
        )
        assertEquals(composition, lines[lines.lastIndex - 1])
    }

    @Test
    fun `the four built-in designs do not ask for an accent, and a request holds the key exactly when the worked plan it shows has one`() {
        for (family in listOf("diagonal", "orbit", "arch", "fullbleed")) {
            assertFalse("headlineAccent" in compactPlanText(builtInPlan(family)!!), family)
        }
        assertEquals(
            workedPlanFor(concepts[0])!!.headlineAccent != HeadlineAccent.NONE,
            "headlineAccent" in planUserPrompt(brief())
        )
    }

    @Test
    fun `a request to revise a plan with an accent sends the key, and the request for a plan without one does not`() {
        val asked = examplePlan.copy(headlineAccent = HeadlineAccent.LAST_LINE)
        assertTrue(
            "\"headlineAccent\":\"lastLine\"" in planUserPrompt(brief(revises = encodePlan(asked))).replace(": ", ":")
        )
        assertFalse("headlineAccent" in planUserPrompt(brief(revises = encodePlan(examplePlan))))
    }
}
