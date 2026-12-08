package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.provedTypeSets
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.designSystemSpecs
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.design.picture.designLook
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.photographExamples
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * What a person sees from "New layout" on the two example campaigns, with the type sets that fit each campaign's words
 * on its standard design as a production tries them.
 */
@Tag("slow")
class SystemExampleCampaignsTest {
    @TempDir
    lateinit var dir: Path

    /**
     * The concepts of the first three requests of [campaignId], three candidates each, as `family` or `family [system]`
     * per candidate.
     */
    private fun table(campaignId: String, examples: Path = photographExamples): Pair<PictureKind?, List<String>> = runBlocking {
        val app = layoutApp(
            dir,
            ScriptedGemini { _, input, _ -> goodAnswerFor(input) },
            designSystems = systemPlanIds,
            folder = "ws-" + campaignId + "-" + examples.fileName,
            examples = examples
        )
        val context = app.layoutContext(campaignId)
        val kind = app.designLook(context, send = false).kind
        val base = checkNotNull(builtInTemplate(app.campaigns.require(campaignId).templateId)) { "the campaign's design is a standard one" }
        val sets = provedTypeSets(base, context.proof)
        kind to (0..2).map { round ->
            conceptsFor(3, kind, context.proof.tokens, round, sets, app.designSystemSpecs()).joinToString(", ") { planTypeWord(it.family) + (it.system?.let { s -> " [$s]" } ?: "") }
        }
    }

    @Test
    fun `the example campaigns' first three requests with the repository's examples, which show a product and a backdrop, offer every system`() {
        val (golden, goldenRows) = table(GOLDEN, examplesFolder)
        val (larkwell, larkwellRows) = table("summer-refresh", examplesFolder)
        assertEquals(PictureKind.PRODUCT, golden)
        assertEquals(PictureKind.PRODUCT, larkwell)
        // The table the two campaigns had before a system could need the product free: every system, because the
        // product is a cut-out over its backdrop.
        val rows = listOf(
            "arch, diagonal [red-geometric], orbit [calm-round]",
            "fullbleed [tinted-field], arch, diagonal [flash-script]",
            "orbit [calm-round], fullbleed [tinted-field], arch"
        )
        assertEquals(rows, goldenRows)
        assertEquals(rows, larkwellRows)
    }

    @Test
    fun `the example campaigns' first three requests from one uncut photograph each, and the script type set fits both campaigns' words`() {
        val (golden, goldenRows) = table(GOLDEN)
        assertEquals(PictureKind.PACK_SHOT, golden)
        assertEquals(
            listOf(
                "arch, diagonal [flash-script], orbit",
                "fullbleed, arch, diagonal [flash-script]",
                "orbit, fullbleed, arch"
            ),
            goldenRows,
            "one uncut photograph: the round, tinted and red systems lie over the picture"
        )
        val (larkwell, larkwellRows) = table("summer-refresh")
        assertEquals(PictureKind.SCENE, larkwell)
        assertEquals(
            listOf(
                "fullbleed, diagonal [flash-script], arch",
                "orbit, fullbleed, diagonal [flash-script]",
                "arch, orbit, fullbleed"
            ),
            larkwellRows,
            "one uncut photograph: only the script system, which keeps off the product"
        )
    }

    @Test
    fun `the script type set is among those that fit each example campaign's words on its standard design, so the script system is offered to both`() = runBlocking {
        for (id in listOf(GOLDEN, "summer-refresh")) {
            val app = layoutApp(
                dir,
                ScriptedGemini { _, input, _ -> goodAnswerFor(input) },
                designSystems = systemPlanIds,
                folder = "sets-" + id
            )
            val context = app.layoutContext(id)
            val base = checkNotNull(builtInTemplate(app.campaigns.require(id).templateId))
            assertTrue(TypeSet.SCRIPT in provedTypeSets(base, context.proof), id)
        }
    }
}
