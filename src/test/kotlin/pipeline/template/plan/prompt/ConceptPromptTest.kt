package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a candidate is told of its stance in the concept block. */
class ConceptPromptTest {
    private val pack = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens)
    private val product = conceptsFor(3, PictureKind.PRODUCT, migasol.tokens)

    private fun blockOf(concept: PlanConcept, all: List<PlanConcept>): List<String> {
        val brief = PlanBrief(
            brandName = "MigaSol",
            voice = null,
            tokens = migasol.tokens,
            message = "Make mornings golden",
            cta = null,
            eyebrow = null,
            legalRequired = false,
            products = listOf(PlanProduct("Hot Cake Mix", "Classic pancake mix")),
            audience = "Families",
            region = "Mexico",
            languages = listOf("en"),
            formats = builtInFormats(),
            concept = concept,
            others = all.filter { it !== concept },
            number = all.indexOf(concept) + 1,
            of = all.size
        )
        val lines = planUserPrompt(brief).lines()
        val at = lines.indexOf("YOUR CONCEPT")

        return lines.drop(at).takeWhile { it.isNotEmpty() }
    }

    @Test
    fun `each position is told how its words are aligned, where its logo goes and its button form, after the button color`() {
        val first = blockOf(pack[0], pack)
        val third = blockOf(pack[2], pack)
        val at = first.indexOf("button: accent")

        assertEquals("the words: aligned left in all five shapes", first[at + 1])
        assertEquals("the logo: topLeft in every shape", first[at + 2])
        assertEquals("the button: \"shape\": \"pill\", \"icon\": \"arrow\" in every shape", first[at + 3])
        assertTrue("the words: centered in all five shapes" in third)
        assertTrue("the logo: top in every shape" in third)
        assertTrue("the button: \"shape\": \"rounded\", \"icon\": \"chevron\" in every shape" in third)
    }

    @Test
    fun `the tone line is the stance's tone for a product and a pack shot, and the sentence that the studio writes it follows`() {
        val central = blockOf(product[2], product)
        val others = blockOf(product[0], product)

        assertTrue("the photograph: tone \"mono\" in every shape" in central, central.toString())
        assertTrue("the photograph: tone \"none\" in every shape" in others, others.toString())
        assertEquals(
            "The studio writes the alignment, the logo place, the button form, the type set and the tone of this candidate itself; spend your answer on where the picture goes, where the words go and what the decoration is.",
            central.single { it.startsWith("The studio writes") }
        )
    }

    @Test
    fun `a campaign with no photograph is told no tone, and the sentence leaves the tone out`() {
        val none = conceptsFor(3, null, migasol.tokens)
        val block = blockOf(none[0], none)

        assertFalse(block.any { it.startsWith("the photograph:") }, block.toString())
        assertEquals(
            "The studio writes the alignment, the logo place, the button form and the type set of this candidate itself; spend your answer on where the picture goes, where the words go and what the decoration is.",
            block.single { it.startsWith("The studio writes") }
        )
    }

    @Test
    fun `the others' places and alignments in square are told to a candidate so that it does not copy them`() {
        val first = blockOf(pack[0], pack).single { it.startsWith("The other candidates") }
        val second = blockOf(pack[1], pack).single { it.startsWith("The other candidates") }
        val third = blockOf(pack[2], pack).single { it.startsWith("The other candidates") }

        assertTrue(first.endsWith("yours must not look like them: theirs put the picture on the left and on top in square, with the words aligned right and centered."), first)
        assertTrue(second.endsWith("yours must not look like them: theirs put the picture on the right and on top in square, with the words aligned left and centered."), second)
        assertTrue(third.endsWith("yours must not look like them: theirs put the picture on the right and on the left in square, with the words aligned left and right."), third)
    }

    @Test
    fun `a full-bleed candidate's others are told it covers the page, and a concept with no stance has the sentence as it was`() {
        val scene = conceptsFor(3, PictureKind.SCENE, migasol.tokens)
        val first = blockOf(scene[1], scene).single { it.startsWith("The other candidates") }

        assertTrue(first.endsWith("theirs put the picture over the whole page and on top in square, with the words aligned left and centered."), first)

        val bare = pack.map { it.copy(stance = null) }
        val sentence = blockOf(bare[0], bare).single { it.startsWith("The other candidates") }

        assertTrue(sentence.endsWith("yours must not look like them."), sentence)
        assertFalse(blockOf(bare[0], bare).any { it.startsWith("the words:") || it.startsWith("The studio writes") })
    }

    @Test
    fun `a candidate that carries a system is told no button form, and a pack shot's system is told no tone to keep`() {
        val cleared = systemSpecs.map { it.id }.toSet()
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 0, TypeSet.entries, systemSpecs, cutOut = false, cleared = cleared)
        val system = concepts.first { it.system == "red-geometric" || it.system == "calm-round" }
        val block = blockOf(system, concepts)

        assertFalse(block.any { it.startsWith("the button:") && it.contains("shape") }, block.toString())
        assertEquals(
            "The studio writes the alignment, the logo place, the type set and the tone of this candidate itself; spend your answer on where the picture goes, where the words go and what the decoration is.",
            block.single { it.startsWith("The studio writes") }
        )
        assertTrue("the photograph: tone \"none\" in every shape" in block, block.toString())
        assertFalse(block.any { it.contains("the photograph tone") }, "a pack shot's system keeps no photograph tone: $block")
    }

    @Test
    fun `each density has its one sentence, told in a line after the motif line`() {
        assertEquals("density: quiet: one or two devices in each of square, portrait and landscape, a calm ground around the words, no texture marks.", densitySentence(Density.QUIET))
        assertEquals("density: balanced: two to four devices in each of square, portrait and landscape, at least one crossing the picture's edge.", densitySentence(Density.BALANCED))
        assertEquals(
            "density: rich: four to six devices in each of square, portrait and landscape, at least two crossing the picture's edge and one lying over another, a texture mark, and devices in the wide and strip banners (\"banners\").",
            densitySentence(Density.RICH)
        )

        for (density in Density.entries) {
            val asked = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, density = density)
            val block = blockOf(asked[0], asked)
            val at = block.indexOfFirst { it.startsWith("motif: ") }

            assertEquals(densitySentence(density), block[at + 1], block.toString())
            assertEquals(1, block.count { it.startsWith("density: ") }, block.toString())
        }
    }

    @Test
    fun `a request that names no density has no density line, and the block is as it was`() {
        for (concept in pack)
            assertFalse(blockOf(concept, pack).any { it.startsWith("density:") }, concept.id)
    }
}
