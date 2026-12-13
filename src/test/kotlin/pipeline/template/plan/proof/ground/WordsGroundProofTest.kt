package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val SYSTEMS_FOLDER = "src/main/resources/layouts/systems"

private val builtInPlanFiles = listOf("arch", "diagonal", "fullbleed", "orbit").map { "src/main/resources/layouts/built-in/$it.json" }

/** What the proof says of the ground under the words (WordsGround.kt), and nothing else it says. */
private fun groundSentences(problems: List<String>) = problems.filter { "its words have contrast" in it }

@Tag("slow")
class WordsGroundProofTest {
    @Test
    fun `every system plan and every built-in plan has words that can be read on the ground under them, in every language and with both copy cases, where the proof refuses and the wide banners of a system plan are notes`() = runBlocking {
        val templates = systemPlanIds.map { id ->
            val text = Files.readString(Path.of("$SYSTEMS_FOLDER/$id.json"))
            "system $id" to assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(text, "system-$id"), id).value.template
        } + builtInPlanFiles.map { it to compiled(readPlan(it)) }
        assertTrue(templates.size >= 8, templates.map { it.first }.toString())

        for ((name, template) in templates)
            for (brand in exampleBrands)
                assertEquals(
                    emptyList(),
                    groundSentences(proveTemplate(template, proofCampaignOf(brand)).problems),
                    "$name ${brand.id}"
                )
    }

    @Test
    fun `an ink ring behind ink words is refused by the proof and by the picture rules, and a ring that sets no color apart is not`() = runBlocking {
        fun ringed(color: Role) = basePlan.withShape(AspectClass.SQUARE) {
            it.copy(background = Role.SURFACE, panels = listOf(Panel(PanelShape.RING, Area(0, 0, 12, 12), color, 100, false)))
        }

        val ink = ringed(Role.INK)
        assertEquals(emptyList(), checkPlan(ink), "the cell rules let the words lie over a device")
        val refused = groundSentences(proveTemplate(compiled(ink), proofCampaignOf(migasol)).problems)
        assertTrue(refused.isNotEmpty() && refused.all { "square" in it || "Square" in it }, refused.toString())
        assertTrue(refused.any { "its words have contrast 1.0 to 1 where panel 1 lies under them" in it }, refused.toString())
        val found = pictureFindings(
            compiled(ink),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            emptyList()
        )
        assertTrue(found.any { it.kind == Kind.WORDS_GROUND && it.shape == AspectClass.SQUARE }, found.map { it.sentence }.toString())

        val quiet = ringed(Role.SURFACE)
        assertEquals(emptyList(), checkPlan(quiet))
        assertEquals(emptyList(), groundSentences(proveTemplate(compiled(quiet), proofCampaignOf(migasol)).problems), "the control: a ring in the ground's own color")
    }
}
