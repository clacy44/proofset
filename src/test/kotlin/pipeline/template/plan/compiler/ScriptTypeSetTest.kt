package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.render.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.render.brandFamilies
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.Pairing
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.typedTemplate
import io.github.clacy44.creative.pipeline.template.under
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private const val SCRIPT_FACE = "Kaushan Script"

/**
 * What the script type set rests on: the bundled face, the letters of the languages it must draw, and what the proof
 * does with a headline it cannot draw.
 */
class ScriptTypeSetTest {
    private val face = exampleFonts.resolve(FontRef(SCRIPT_FACE, 400), migasol.tokens)

    /** The characters of [text] that the script face cannot draw. */
    private fun missing(text: String): String = text.filter { face.font.canDisplayUpTo(it.toString()) != -1 }

    @Test
    fun `the face is bundled with its license, one weight, and is named in the manifest and in the readme`() {
        assertFalse(face.fallback, "the family is registered")
        val family = exampleFonts.families().single { it.family == SCRIPT_FACE }
        assertEquals(listOf(400), family.weights)
        assertEquals("bundled", family.source)
        assertTrue(Files.size(Path.of("src/main/resources/fonts/OFL-KaushanScript.txt")) > 1_000)
        assertTrue("| Kaushan Script |" in Files.readString(Path.of("src/main/resources/fonts/README.md")))
        assertEquals(SCRIPT_FAMILY, SCRIPT_FACE)
        assertFalse(
            SCRIPT_FACE in exampleFonts.brandFamilies().map { it.family },
            "a brand's typography does not name the script face"
        )
        assertEquals(
            listOf("Inter", "Outfit", "Oswald", "Playfair Display"),
            exampleFonts.brandFamilies().map { it.family }
        )
    }

    @Test
    fun `the face draws Spanish, French, German, Portuguese, Polish, Swedish, Turkish and Czech, with the marks of the Spanish sentence, and it lacks Greek, Cyrillic and the Vietnamese stacks`() {
        val drawn = mapOf(
            "Spanish" to "áéíóúüñÁÉÍÓÚÜÑ¿¡",
            "French" to "àâçèéêëîïôùûüÿœæÀÂÇÈÉÊËÎÏÔÙÛÜŸŒÆ",
            "German" to "äöüßÄÖÜ",
            "Portuguese" to "ãõÃÕ",
            "Polish" to "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ",
            "Swedish" to "åäöÅÄÖ",
            "Turkish" to "ğıİşĞŞ",
            "Czech" to "čďěňřšťůžČĎĚŇŘŠŤŮŽ",
            "marks" to "0123456789%&!?'\"-–—…€£©®™"
        )
        for ((name, text) in drawn) assertEquals("", missing(text), name)
        for ((name, text) in mapOf("Greek" to "ΩΑΒΓ", "Cyrillic" to "Привет", "Vietnamese stacks" to "ặếồ", "arrow" to "→")) assertTrue(missing(text).isNotEmpty(), name)
    }

    /** The campaign of the example brand set in Inter, which draws Cyrillic, with this headline in every language. */
    private fun campaignWith(headline: String): ProofCampaign {
        val base = proofCampaignOf(larkwell)
        val tokens: BrandTokens = larkwell.under(Pairing("Inter", FontRef("Inter", 600), FontRef("Inter", 400)))
        return ProofCampaign(
            tokens,
            base.fonts,
            base.locales,
            base.customFormats,
            base.copy.mapValues { (_, copy) -> copy.copy(headline = headline) }
        )
    }

    @Test
    fun `a script headline in Spanish is drawn at every size, and one with letters the face lacks is refused by the proof while the brand's own face draws it`() = runBlocking {
        val diagonal = checkNotNull(builtInTemplate("diagonal"))
        val spanish = proofCampaignOf(migasol)
        assertEquals(
            emptyList(),
            proveTemplate(typedTemplate(diagonal, TypeSet.SCRIPT), spanish).problems.filter { "no glyph" in it }
        )
        val russian = campaignWith("Привет, лето")
        assertEquals(
            emptyList(),
            proveTemplate(diagonal, russian).problems.filter { "no glyph" in it },
            "the brand's own face draws it"
        )
        val refused = proveTemplate(typedTemplate(diagonal, TypeSet.SCRIPT), russian).problems.filter { "no glyph" in it }
        assertTrue(
            refused.isNotEmpty() && refused.all { "headline: the font has no glyph for some of the words" in it },
            refused.toString()
        )
    }

    @Test
    fun `a campaign whose words the script face cannot draw is not offered the script set, and falls back to the brand's own face`() {
        val diagonal = checkNotNull(builtInTemplate("diagonal"))
        val sets = fittingTypeSets(diagonal, campaignWith("Привет, лето"))
        assertFalse(TypeSet.SCRIPT in sets, sets.toString())
        assertTrue(TypeSet.CLASSIC in sets)
        assertTrue(TypeSet.SCRIPT in fittingTypeSets(diagonal, proofCampaignOf(migasol)), "the example words are drawn")
    }
}
