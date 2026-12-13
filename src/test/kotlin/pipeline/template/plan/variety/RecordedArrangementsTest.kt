package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** One recorded design: the stored plan's file, the name a person reads, and the campaign it was made for. */
private class Recorded(
    val file: String,
    val name: String,
    val campaign: String
)

private val recorded = listOf(
    Recorded("live-strideon-diagonal-surge", "Diagonal Surge", "strideon"),
    Recorded("live-strideon-full-trail-poster", "Full Trail Poster", "strideon"),
    Recorded("live-strideon-crisp-trail-split", "Crisp Trail Split", "strideon"),
    Recorded("live-summer-refresh-angled-brush-cut", "Angled Brush Cut", "larkwell"),
    Recorded("live-larkwell-deep-scrim-corner", "Deep Scrim Corner", "larkwell"),
    Recorded("live-larkwell-warm-arc-script", "Warm Arc & Script", "larkwell")
)

private const val SAME_STRIDEON_PAIR = "Full Trail Poster / Crisp Trail Split"

private const val LARKWELL_PAIR = "Deep Scrim Corner / Warm Arc & Script"

/**
 * The six recorded designs of two live productions, proved as a studio proves them: what the proof keeps of how each is arranged at the 17 sizes decides which
 * pairs of one campaign are the same arrangement. Full Trail Poster and Crisp Trail Split are, and neither Diagonal Surge nor Angled Brush Cut is the same as
 * any other design of its campaign. For Deep Scrim Corner and Warm Arc & Script nothing is asserted and the count is only printed: the stored plan that stands
 * for them here has no located product and not the campaign's own copy, so the proof builds it differently from the production, which reads that pair as the same
 * arrangement (the replay's report carries that line).
 */
@Tag("slow")
class RecordedArrangementsTest {
    private val strideonBrand = galleryBrands.first { it.id == "strideon" }

    private fun pictureOf(campaign: String): Triple<BrandTokens, CreativeContent, Boolean> =
        if (campaign == "strideon") {
            val located = strideon.first().facts.heroSubject()

            Triple(strideonBrand.tokens, strideonBrand.content(strideonBrand.productIds.first(), "en").copy(heroSubject = located), true)
        } else {
            Triple(larkwell.tokens, larkwell.content(larkwell.products.first(), "en"), false)
        }

    /** The prints of the stored design [design] after the proof of its template, with its wide and strip layouts written by the laws as they write them today when [laws]. */
    private fun printsOf(design: Recorded, laws: Boolean): Map<String, SizePrint> {
        val (tokens, content, located) = pictureOf(design.campaign)
        val stored = Files.readString(Path.of("src/test/resources/layout-live/${design.file}.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val campaign = DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(tokens), located)
        val laid = if (laws) expandDirection(checkNotNull(plan.direction), campaign).plan else plan
        val written = plan.copy(layouts = plan.layouts.copy(wide = laid.layouts.wide, strip = laid.layouts.strip))
        val template = assertIs<PlanResult.Ok<io.github.clacy44.creative.pipeline.template.Template>>(compilePlan(written, design.file)).value
        val proof = runBlocking { proveTemplate(template, ProofCampaign(tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to content))) }

        return proof.prints
    }

    private fun tableOf(laws: Boolean): Pair<String, Set<String>> {
        val prints = recorded.associate { it.name to printsOf(it, laws) }
        val lines = mutableListOf<String>()
        val alike = mutableSetOf<String>()

        for (design in prints)
            lines += "${design.key}: ${design.value.size} sizes: " + design.value.entries.joinToString(" ") {
                "${it.key}=${it.value.edge}/${"%.2f".format(it.value.share)}/${"%.2f".format(it.value.wordsX)},${"%.2f".format(it.value.wordsY)}/${if (it.value.overPhoto) "on" else "off"}"
            }

        for (campaign in recorded.groupBy { it.campaign }.values)
            for (first in campaign.indices)
                for (second in first + 1 until campaign.size) {
                    val a = campaign[first].name
                    val b = campaign[second].name
                    val shared = sharedSizes(prints.getValue(a), prints.getValue(b))

                    lines += "arrangements shared: $a / $b: ${shared.size} of ${prints.getValue(a).size} (${shared.joinToString(", ")})"

                    if (isSameArrangement(prints.getValue(a), prints.getValue(b)))
                        alike += "$a / $b"
                }

        return lines.joinToString("\n") to alike
    }

    @Test
    fun `only the two pairs the critics named are the same arrangement, measured on the six recorded designs`() {
        val builtIn = builtInFormats().size
        val (asStored, storedAlike) = tableOf(laws = false)
        val (today, todayAlike) = tableOf(laws = true)

        println("TABLE AS STORED ($builtIn sizes)\n$asStored\nflagged: $storedAlike")
        println("TABLE LAWS TODAY\n$today\nflagged: $todayAlike")

        assertEquals(setOf(SAME_STRIDEON_PAIR), todayAlike - LARKWELL_PAIR, today)
    }
}
