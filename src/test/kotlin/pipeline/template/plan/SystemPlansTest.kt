package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.ASKED_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val SYSTEMS_FOLDER = "src/main/resources/layouts/systems"

/**
 * The system plans (layouts/systems): each is a finished plan that reproduces one reference, held to what the built-in
 * plans are held to.
 */
@Tag("slow")
class SystemPlansTest {
    private fun textOf(id: String): String = Files.readString(Path.of("$SYSTEMS_FOLDER/$id.json"))

    @Test
    fun `the ids that are listed are the files that are there`() {
        val onFile = Files.list(Path.of(SYSTEMS_FOLDER)).use { files -> files
            .map { it.fileName.toString().removeSuffix(".json") }
            .sorted()
            .toList() }
        assertEquals(onFile, systemPlanIds.sorted())
        assertTrue(systemPlanIds.isNotEmpty())
    }

    @Test
    fun `every system plan decodes with the strict reader, is found by its id and is written the way the plan writes itself`() {
        for (id in systemPlanIds) {
            val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(textOf(id)), id).value
            assertEquals(plan, systemPlan(id), id)
            assertEquals(plan, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(plan)), id).value, id)
            assertTrue(
                plan.idea.isNotBlank() && plan.idea.length <= ASKED_IDEA_LENGTH,
                "$id idea has ${plan.idea.length} characters"
            )
        }

        assertNull(systemPlan("no-such-system"))
    }

    @Test
    fun `a system plan that is missing or that cannot be read is a failure that names its file`() {
        assertEquals(
            "the system plan /layouts/systems/gone.json is missing from the resources",
            assertFailsWith<IllegalStateException> { readSystemPlans(listOf("gone")) { null } }.message
        )
        val message = assertNotNull(
            assertFailsWith<IllegalStateException> { readSystemPlans(listOf("broken")) { "{}" } }.message
        )
        assertTrue(message.startsWith("the system plan /layouts/systems/broken.json cannot be read: "), message)
    }

    @Test
    fun `every system plan passes every check of the plan, compiles and passes the proof for both example brands in every language`() = runBlocking {
        for (id in systemPlanIds) {
            val accepted = assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(textOf(id), "system-$id"), id).value
            assertEquals(emptyList(), checkPlan(accepted.plan), id)

            for (brand in exampleBrands)
                assertEquals(
                    emptyList(),
                    proveTemplate(accepted.template, proofCampaignOf(brand)).problems,
                    "$id ${brand.id}"
                )
        }
    }
}
