package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.ExampleKind
import io.github.clacy44.creative.pipeline.template.plan.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.promptWord
import io.github.clacy44.creative.pipeline.template.plan.workedExampleFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What a candidate that carries a system is told (PlanPrompt.kt), and that a candidate that carries none is told what
 * it always was.
 */
class SystemPromptTest {
    private fun brief(concept: PlanConcept, all: List<PlanConcept>) = PlanBrief(
        brandName = "MigaSol",
        voice = "Warm and plain",
        tokens = migasol.tokens,
        message = "Make mornings golden",
        cta = "Find a store",
        eyebrow = "New in Mexico",
        legalRequired = true,
        products = listOf(PlanProduct("Hot Cake Mix", "Classic pancake mix")),
        audience = "Families",
        region = "Mexico",
        languages = listOf("en", "es-MX"),
        formats = builtInFormats(),
        concept = concept,
        others = all.filter { it !== concept },
        number = all.indexOf(concept) + 1,
        of = all.size,
        example = workedExampleFor(concept)?.let { compactPlanText(it.plan) },
        exampleKind = workedExampleFor(concept)?.kind ?: ExampleKind.FORMAT_ONLY
    )

    private fun lines(concept: PlanConcept, all: List<PlanConcept>) = planUserPrompt(brief(concept, all)).lines()

    // A scene shown as a cut-out: the systems that keep the product free are offered only then (PlanConcept.kt,
    // conceptsFor cutOut).
    private val scene = conceptsFor(
        3,
        PictureKind.SCENE,
        migasol.tokens,
        0,
        TypeSet.entries,
        systemSpecs,
        cutOut = true
    )
    private val pack = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 0, TypeSet.entries, systemSpecs)

    private fun header(id: String) =
        "The studio's \"$id\" system, as a plan: the target look for this candidate. Keep its devices, proportions and type; move the boxes only as far as this campaign's words, pictures and rule 9 need. An answer that is this plan unchanged is refused."

    private val notMade = "It was not made for this campaign: where it differs from YOUR CONCEPT (where the picture and the words go, the color under the words, the button, the type set, the motif, the ground), from the badge words, or from rule 9, PICTURES and COMPOSITION, follow those, not the example."

    @Test
    fun `a candidate that carries a toned system is told the system, its devices, its type set and its tone, and is shown the system's plan under the system header`() {
        val concept = scene.single { it.system == "red-geometric" }
        val spec = systemSpecs.single { it.id == "red-geometric" }
        val text = lines(concept, scene)
        val at = text.indexOf("typeSet: write \"typeSet\": \"${spec.typeSet.promptWord()}\"")
        assertTrue(at > 0, text.toString())
        assertEquals("system: \"red-geometric\" (${spec.plan.name}): ${spec.plan.idea}", text[at + 1])
        assertEquals(
            "This candidate is a system: the worked example below is its target. Keep its devices: bandDown, triangleOutline, bandDownOutline, leanRight, the type set \"${spec.typeSet.promptWord()}\", the photograph tone \"${spec.tone.promptWord()}\". " +
                "The studio refuses an answer that has none of those shapes or leaves out that type set or tone. Where COMPOSITION in the standing instructions differs from the system, follow the system.",
            text[at + 2]
        )
        assertTrue(
            text[at + 3].startsWith("the words sit on: ${concept.wordsOn.name.lowercase()}"),
            "the words' line follows the system block"
        )
        val example = text.indexOf("WORKED EXAMPLE")
        assertEquals(header("red-geometric"), text[example + 1])
        assertEquals(notMade, text[example + 2])
        assertEquals(compactPlanText(spec.plan).lines().first(), text[example + 3])
        for (other in listOf("A finished ", "The studio's own ", "It shows the format only")) assertFalse(
            text.any { it.startsWith(other) },
            other
        )
        assertEquals(1, text.count { it.startsWith("system: ") })
    }

    @Test
    fun `a system with no tone leaves the tone out of its sentence`() {
        val concept = pack.single { it.system == "flash-script" }
        val text = lines(concept, pack)
        val at = text.indexOfFirst { it.startsWith("system: \"flash-script\"") }
        assertTrue(at > 0)
        assertEquals(
            "This candidate is a system: the worked example below is its target. Keep its devices: bandUp, brush, the type set \"script\". " +
                "The studio refuses an answer that has none of those shapes or leaves out that type set or tone. Where COMPOSITION in the standing instructions differs from the system, follow the system.",
            text[at + 1]
        )
        assertEquals(header("flash-script"), text[text.indexOf("WORKED EXAMPLE") + 1])
    }

    @Test
    fun `the other candidates are told which of them carries a system`() {
        val arch = pack.first { it.system == null }
        val text = planUserPrompt(brief(arch, pack))
        assertTrue("a \"diagonal\" layout with the words on accent in the \"script\" type set in the \"flash-script\" system" in text, text)
        assertEquals(1, Regex("in the \"flash-script\" system").findAll(text).count(), "named once, for the candidate that carries it")
        val plainOthers = pack.map { it.copy(system = null) }
        assertFalse(
            "system\"" in planUserPrompt(brief(plainOthers.first(), plainOthers)).substringAfter("The other candidates")
        )
    }

    @Test
    fun `the prompt of a candidate with no system is byte for byte what it was before systems`() {
        // Nothing offered (none of the caps, script and kicker type sets), so no candidate carries a system: every
        // prompt is the plain one.
        val offered = TypeSet.entries - TypeSet.SCRIPT - TypeSet.CAPS - TypeSet.KICKER
        for (kind in PictureKind.entries + null) {
            val plain = conceptsFor(3, kind, migasol.tokens, 0, offered)
            val laid = conceptsFor(3, kind, migasol.tokens, 0, offered, systemSpecs)
            assertEquals(plain, laid, "$kind")
            for ((p, l) in plain.zip(laid)) assertEquals(
                planUserPrompt(brief(p, plain)),
                planUserPrompt(brief(l, laid)),
                "$kind ${p.id}"
            )
        }
        // The standing instructions are not touched either.
        assertFalse("system:" in planSystemPrompt())
        assertTrue(planSystemPrompt().length <= 20_500)
    }

    @Test
    fun `a revision has no system`() {
        val base = brief(pack.first(), pack)
        val revision = planUserPrompt(
            PlanBrief(
                base.brandName,
                base.voice,
                base.tokens,
                base.message,
                base.cta,
                base.eyebrow,
                base.legalRequired,
                base.products,
                base.audience,
                base.region,
                base.languages,
                base.formats,
                revises = encodePlan(examplePlan),
                direction = "bigger"
            )
        )
        assertFalse("system: " in revision)
    }
}
