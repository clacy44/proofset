package io.github.clacy44.creative.pipeline.template.plan.direct.codec

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.studio.design.store.templateDigest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The direction field of the plan is never written when it is null, so every stored plan keeps its bytes and its digest. */
class DirectionDigestTest {
    /** Every plan on file that a plan is read from: the built-in, example, system and worked plans, and the test plans. */
    private val storedPlans: List<Path> = listOf(
        "src/main/resources/layouts/example-plan.json",
        "src/main/resources/layouts/built-in",
        "src/main/resources/layouts/systems",
        "src/main/resources/layouts/worked",
        "src/test/resources/layout-plans",
        "src/test/resources/layout-fill-plans"
    ).flatMap { entry ->
        val path = Path.of(entry)

        if (Files.isDirectory(path)) Files.list(path).use { files -> files.filter { it.toString().endsWith(".json") }.sorted().toList() } else listOf(path)
    }

    private fun built(plan: LayoutPlan): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "made-test")).value

    private fun plan(path: Path): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(path)), path.toString()).value

    @Test
    fun `the plans on file are found, and a plan with no direction is written without the key`() {
        assertTrue(storedPlans.size > 30, "the plans on file: ${storedPlans.size}")

        for (path in storedPlans) {
            val plan = plan(path)
            assertNull(plan.direction, path.toString())

            val written = encodePlan(plan)
            assertFalse("direction" in Json.parseToJsonElement(written).let { (it as JsonObject).keys }, path.toString())
            assertEquals(plan, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written)).value, path.toString())
        }
    }

    @Test
    fun `a plan with a direction of its own is written with the key, and read back as it was`() {
        for (reference in referenceDirections) {
            val withDirection = basePlan.copy(direction = reference.answer.direction)
            val written = encodePlan(withDirection)
            assertTrue("\"direction\":" in written, reference.file)
            assertEquals(withDirection, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED)).value, reference.file)
            assertEquals(encodePlan(basePlan), written.replace(Regex(",\"direction\":\\{.*\\}\\}$"), "}"), reference.file)
        }
    }

    @Test
    fun `a direction that says only the defaults is written as an empty object`() {
        val written = encodePlan(basePlan.copy(direction = ArtDirection()))
        assertTrue(written.endsWith(",\"direction\":{}}"), written.takeLast(40))
        assertEquals(ArtDirection(), assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED)).value.direction)
    }

    @Test
    fun `the studio's stamp is the only part of a direction that tells a style, and it is written only when it is there`() {
        val plain = encodePlan(basePlan.copy(direction = ArtDirection(arrangement = Arrangement.FULL)))
        val stamped = encodePlan(basePlan.copy(direction = ArtDirection(arrangement = Arrangement.FULL, style = Style.PHOTO_LED)))
        assertFalse("\"style\"" in plain)
        assertTrue("\"style\":\"photoLed\"" in stamped)
    }

    @Test
    fun `a direction compiles into the story and the directed flag only, so the rest of the template and its digest are as without one`() {
        for (path in storedPlans.take(6)) {
            val plan = plan(path)
            val plain = built(plan)
            val directed = built(plan.copy(direction = referenceDirections.first().answer.direction))
            assertTrue(directed.directed, path.toString())

            val rest = directed.copy(story = null, directed = false)
            assertEquals(encodeTemplate(plain), encodeTemplate(rest), path.toString())
            assertEquals(templateDigest(plain), templateDigest(rest), path.toString())
        }
    }
}
